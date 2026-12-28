# Dhan Folio product completion matrix

This is the code-level status after the personal cost and statement comparison increment. “Done locally” means implemented and covered by local automated or browser checks. It does not mean production ready or tested on the OnePlus. The product is **not complete**.

| Requirement | Status | Evidence / next work |
| --- | --- | --- |
| Five tabs and Light/Dark/System | Done locally | Home, Activity, Pay, Insights, Profile; web theme and persistence checks passed. Native theme changes still need a phone check. |
| Supabase email OTP, profile onboarding, persistent session | Done locally | Lesson 3–4 fixtures and backend tests; real hosted HTTPS/domain/email flow remains unverified. |
| Accounts, income/expense/transfers, categories, budgets, reports | Done locally for current model | Calendar/custom periods, no/positive/full rollover, manual future plans, daily allowance and projection. Cross-currency conversion and recurring-plan aggregation remain open. |
| Shared expenses and group settlements | Done locally | Lesson 8 backend and UI; on-device and real reimbursement checks remain open. |
| UPI SMS/notification detection and duplicate review | Done locally in code | Local simulated UPI test passes; Android permission and alert delivery need device testing. |
| UPI external handoff and camera QR | Implemented locally, device pending | QR-only camera, typed ID and paste, supported fields retained, pending draft and manual review. External app compatibility, camera and cancel-return need OnePlus testing. Some provider-specific signed/dynamic QR fields are intentionally unsupported until validated. |
| Offline transaction creation and automatic sync | Done locally for recent manual entries | Durable queue now saves creation, edits, trash and restore against the last 100 active/trash snapshots. Stable operation IDs, backend revisions and conflict review prevent duplicate movements and blind overwrites. Multi-device conflicts require manual discard/re-edit; live phone and hosted auth tests remain open. |
| Connected manual transaction correction and trash | Done locally for unlinked manual entries | Revision checked amount/account changes; 30-day trash, restore and balance reversal. Linked UPI, refunded, shared and recurring records require dedicated correction workflows. |
| Recurring transactions and reminders | Done locally | Lesson 11 tests and Android bundle; actual notification delivery, timezone and clock behavior need device tests. |
| Account reconciliation and CSV comparison | Partial | Backend balance reconciliation exists. Profile compares pasted four-column CSV against ledger transactions for an account, marks possible matches, duplicates, ambiguous and unmatched rows, and exports ledger CSV. It never posts a row. Native file picking, statement format mapping, explicit unmatched-row posting, persistent review and bank balance comparison remain open. |
| Refunds and reimbursements | Partial | Later refunds correct the original purchase budget and personal cost, while the cash report shows the receipt month. Linked group payments use the owner's share and settlements add no expense. Applying the profile reimbursement mode across dashboard/budgets, full cash-based reimbursement accounting and unlinked manual transaction matching remain open. |
| Loans, savings goals and cross-currency conversion | Not started as product workflows | Savings rate appears in reports; loans/goals/rate source, overrides and cross-currency transfer fees need design and implementation. |
| Security and lifecycle | Partial | Email verification, password recovery, session list/revoke, biometric local unlock. Authenticator 2FA, security history, reauthentication for sensitive actions, account deletion, user export, encrypted backup/restore and privacy review remain open. |
| AWS hosting | Prepared only | Static build/config/cost guide. Needs approved account, region, domain, backend/database quote, access scope and deployment plus hosted auth test. |
| Personal release | Not complete | OnePlus tests, native permission/policy review, accessibility, backup restore drill, device clock/recovery tests and production security review. |

Next coherent increments: confirmed statement row posting and bank balance reconciliation UI; full cash-based reimbursement accounting; loans/goals and security lifecycle. Each needs dedicated backend and UI tests before a release claim.
