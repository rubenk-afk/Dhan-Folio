package com.pennypilot.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Purchase-value allocation. Native cash changes separately from this ledger-currency value. */
public final class ForeignRefundMath {
    private ForeignRefundMath() {}

    public static BigDecimal quote(BigDecimal originalLedger, BigDecimal originalNative,
            BigDecimal ledgerUsed, BigDecimal nativeUsed, BigDecimal nativeReceived) {
        if(originalLedger==null || originalNative==null || ledgerUsed==null || nativeUsed==null ||
                nativeReceived==null || originalLedger.signum()<=0 || originalNative.signum()<=0 ||
                ledgerUsed.signum()<0 || nativeUsed.signum()<0 || nativeReceived.signum()<=0 ||
                nativeUsed.add(nativeReceived).compareTo(originalNative)>0)
            throw new IllegalArgumentException("Refund exceeds original native purchase");
        BigDecimal cumulative=nativeUsed.add(nativeReceived);
        BigDecimal attributed=cumulative.compareTo(originalNative)==0?originalLedger:
                originalLedger.multiply(cumulative).divide(originalNative,2,RoundingMode.HALF_UP);
        BigDecimal increment=attributed.subtract(ledgerUsed);
        if(increment.signum()<=0 || increment.compareTo(originalLedger.subtract(ledgerUsed))>0)
            throw new IllegalArgumentException("Refund is too small for a positive reporting value");
        return increment;
    }
}
