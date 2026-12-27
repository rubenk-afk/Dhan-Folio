
package com.pennypilot.dto;

import java.math.BigDecimal;
import java.util.List;

public record GroupBalanceResponse(

        Long groupId,
        String groupName,
        BigDecimal totalExpenses,
        List<ParticipantBalance> balances,
        List<SuggestedPayment> suggestedPayments

) {

    public record ParticipantBalance(

            String participantKey,
            Long friendId,
            String name,
            BigDecimal totalPaid,
            BigDecimal totalShare,
            BigDecimal netBalance

    ) {
        public String getExactNet() { return netBalance.setScale(2).toPlainString(); }
    }

    public record SuggestedPayment(

            String fromParticipantKey,
            String fromName,
            String toParticipantKey,
            String toName,
            BigDecimal amount

    ) {
        public String getExactAmount() { return amount.setScale(2).toPlainString(); }
    }
}
