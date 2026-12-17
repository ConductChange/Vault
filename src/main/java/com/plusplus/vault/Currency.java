package com.plusplus.vault;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Currency {

    private final int id;
    private final String name;
    private final String singular;
    private final String plural;
    private final String symbol;
    private final int decimals;
    private final BigDecimal start;

    public Currency(int id, String name, String singular, String plural, String symbol, int decimals,
                    BigDecimal start) {
        this.id = id;
        this.name = name;
        this.singular = singular;
        this.plural = plural;
        this.symbol = symbol;
        this.decimals = decimals;
        this.start = start;
    }

    public int id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String singular() {
        return singular;
    }

    public String plural() {
        return plural;
    }

    public int decimals() {
        return decimals;
    }

    public BigDecimal start() {
        return start;
    }

    public BigDecimal round(BigDecimal amount) {
        return amount.setScale(decimals, RoundingMode.DOWN);
    }

    public String format(BigDecimal amount) {
        BigDecimal rounded = round(amount);
        String plain = rounded.toPlainString();
        int sign = plain.startsWith("-") ? 1 : 0;
        int dot = plain.indexOf('.');
        int end = dot < 0 ? plain.length() : dot;
        StringBuilder out = new StringBuilder(plain.length() + plain.length() / 3 + symbol.length() + 1);
        out.append(plain, 0, sign).append(symbol);
        for (int i = sign; i < end; i++) {
            if (i > sign && (end - i) % 3 == 0) {
                out.append(',');
            }
            out.append(plain.charAt(i));
        }
        out.append(plain, end, plain.length());
        if (symbol.isEmpty()) {
            out.append(' ').append(rounded.compareTo(BigDecimal.ONE) == 0 ? singular : plural);
        }
        return out.toString();
    }
}
