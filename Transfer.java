package com.shaurya.expensesplit;

import java.math.BigDecimal;

/** Stores a suggested payment from one member to another. */
class Transfer {
    final int from;
    final int to;
    final BigDecimal amount;

    Transfer(int from, int to, BigDecimal amount) {
        this.from = from;
        this.to = to;
        this.amount = amount;
    }
}
