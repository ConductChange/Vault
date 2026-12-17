package com.plusplus.vault.ledger;

import com.plusplus.api.DataFile;

import java.io.DataInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class Storage {

    private static final long MIN_JOURNAL = 4 << 20;
    private static final long RETRY = TimeUnit.MINUTES.toNanos(1);

    private final Ledger ledger;
    private final Function<String, DataFile> files;
    private final Logger logger;
    private final DataFile snapshot;
    private int journal;
    private long journalBytes;
    private volatile int first;
    private volatile long snapshotBytes;
    private volatile boolean behind;
    private long retryAt = System.nanoTime();
    private CompletableFuture<Void> compaction = CompletableFuture.completedFuture(null);

    public Storage(Ledger ledger, Function<String, DataFile> files, Logger logger) {
        this.ledger = ledger;
        this.files = files;
        this.logger = logger;
        this.snapshot = files.apply("balances.dat");
    }

    public synchronized void load() throws IOException {
        int gen = 0;
        try (InputStream in = snapshot.read()) {
            if (in != null) {
                Loader loader = new Loader();
                snapshotBytes = replay(in, loader);
                if (loader.gen < 0 || !loader.ended) {
                    throw new IOException("balances.dat is incomplete");
                }
                gen = loader.gen;
            }
        }
        first = gen;
        for (int old = gen - 1; old >= 0 && exists(journal(old)); old--) {
            journal(old).delete();
        }
        journal = gen;
        while (exists(journal(journal))) {
            replayJournal();
            journal++;
        }
        try {
            journal(journal).write(out -> { }).get();
        } catch (ExecutionException e) {
            throw new IOException("Couldn't create " + journal(journal).name(), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
    }

    public synchronized void flush() {
        append();
        boolean due = behind || journalBytes > Math.max(MIN_JOURNAL, snapshotBytes / 2);
        if (due && compaction.isDone() && System.nanoTime() - retryAt >= 0) {
            compact();
        }
    }

    synchronized CompletableFuture<Void> compact() {
        behind = false;
        compaction = compaction.handle((ignored, error) -> null).thenCompose(ignored -> save());
        compaction.whenComplete((ignored, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Couldn't save balances, trying again in a minute", error);
                retryLater();
            }
        });
        return compaction;
    }

    private synchronized CompletableFuture<Void> save() {
        int from = first;
        int next = journal + 1;
        return journal(next).write(out -> { }).thenCompose(created -> {
            synchronized (this) {
                append();
                journal = next;
                journalBytes = 0;
            }
            return snapshot.write(out -> {
                Counter counter = new Counter(out);
                ledger.writeSnapshot(next, counter);
                snapshotBytes = counter.count;
            });
        }).thenRun(() -> {
            for (int gen = from; gen < next; gen++) {
                journal(gen).delete();
            }
            first = next;
        });
    }

    private synchronized void retryLater() {
        behind = true;
        retryAt = System.nanoTime() + RETRY;
    }

    private void append() {
        byte[] payload = ledger.drain();
        if (payload != null) {
            byte[] frame = Frames.frame(payload, payload.length);
            journalBytes += frame.length;
            journal(journal).append(frame).whenComplete((ignored, error) -> {
                if (error != null) {
                    if (!behind) {
                        logger.log(Level.SEVERE, "Couldn't write balance changes, saving everything instead", error);
                    }
                    behind = true;
                }
            });
        }
    }

    public synchronized <T> T whenIdle(Supplier<T> task) {
        return compaction.isDone() ? task.get() : null;
    }

    public void close() {
        CompletableFuture<Void> last;
        synchronized (this) {
            append();
            boolean saved = journalBytes == 0 && !behind;
            last = saved ? compaction : compact();
        }
        await(last);
    }

    private void await(CompletableFuture<Void> future) {
        try {
            future.get(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException e) {
            logger.warning("The last save of balances failed, it will be retried");
        } catch (TimeoutException e) {
            logger.severe("Gave up waiting for balances to save");
        }
    }

    private void replayJournal() throws IOException {
        try (InputStream in = journal(journal).read()) {
            if (in != null) {
                journalBytes += replay(in, new Loader());
            }
        } catch (Frames.Damaged e) {
            logger.warning("The end of " + journal(journal).name() + " was damaged and skipped");
        }
    }

    private static boolean exists(DataFile file) throws IOException {
        try (InputStream in = file.read()) {
            return in != null;
        }
    }

    private DataFile journal(int gen) {
        return files.apply("journal-" + gen + ".dat");
    }

    private long replay(InputStream in, Loader loader) throws IOException {
        DataInputStream data = new DataInputStream(in);
        long bytes = 0;
        byte[] payload;
        while ((payload = Frames.read(data)) != null) {
            Records.read(payload, loader);
            bytes += payload.length + 8;
        }
        return bytes;
    }

    private final class Loader implements Records.Handler {

        int gen = -1;
        boolean ended;

        @Override
        public void gen(int gen, int names) {
            this.gen = gen;
            ledger.restoreNames(names);
        }

        @Override
        public void currency(int id, String name, int decimals, int size) {
            ledger.restoreCurrency(id, name, decimals, size);
        }

        @Override
        public void balance(int id, long hi, long lo, long value, BigInteger big) throws IOException {
            ledger.restoreBalance(id, hi, lo, value, big);
        }

        @Override
        public void name(long key, long hi, long lo) {
            ledger.restoreName(key, hi, lo);
        }

        @Override
        public void end() {
            ended = true;
        }
    }

    private static final class Counter extends FilterOutputStream {

        long count;

        Counter(OutputStream out) {
            super(out);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            out.write(bytes, offset, length);
            count += length;
        }

        @Override
        public void write(int value) throws IOException {
            out.write(value);
            count++;
        }
    }
}
