package vn.nhaminh.api.planning;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class PlanningDtos {
    private PlanningDtos() {}

    // ----- Khoản sắp phải chi -----

    /**
     * loanId có giá trị → khoản trả nợ cho khoản vay đó (không cần categoryId/targetId).
     * loanId trống → khoản chi tiêu thường, bắt buộc có categoryId.
     */
    public record PlannedExpenseRequest(
            Long categoryId,
            Long targetId,
            @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
            @NotBlank @Size(max = 500) String note,
            @NotNull LocalDate dueOn,
            Long loanId) {
        public PlannedExpenseRequest(Long categoryId, Long targetId, BigDecimal amount, String note, LocalDate dueOn) {
            this(categoryId, targetId, amount, note, dueOn, null);
        }
    }

    /** loanId/loanName chỉ có với khoản trả nợ; khi đó categoryId trống, categoryName = "Trả nợ". */
    public record PlannedExpenseView(
            Long id,
            Long categoryId,
            String categoryName,
            Long targetId,
            String targetName,
            BigDecimal amount,
            String note,
            LocalDate dueOn,
            boolean overdue,
            Long loanId,
            String loanName) {}

    // ----- Tiết kiệm -----

    public record SavingsGoalRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 60) String purpose,
            @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal targetAmount,
            LocalDate deadline) {}

    public record ContributionRequest(
            @NotNull SavingsContribution.Type type,
            @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
            @NotNull LocalDate occurredOn,
            @Size(max = 255) String note) {}

    public record ContributionView(
            Long id, SavingsContribution.Type type, BigDecimal amount, LocalDate occurredOn, String note) {}

    public record SavingsGoalView(
            Long id,
            String name,
            String purpose,
            BigDecimal targetAmount,
            BigDecimal savedAmount,
            LocalDate deadline,
            List<ContributionView> recentContributions) {}

    // ----- Tổng hợp cho các ô trên Dashboard -----

    /**
     * pendingTotal: tổng các khoản sắp phải chi chưa chi.
     * savingsNetInMonth: tiền gửi tiết kiệm trừ tiền rút trong tháng (tiền đã rời khỏi ví).
     * totalSaved: tổng số dư của mọi mục tiết kiệm.
     * goldSpentInMonth: tiền mua vàng trong tháng (cũng là tiền đã rời khỏi ví).
     * loanNetInMonth: tiền vay vào trừ tiền trả nợ trong tháng (dương = ví có thêm tiền).
     * totalDebt: tổng số tiền còn nợ của mọi khoản vay (hiện tại).
     * wallet: tiền trong ví hiện tại, tính trên MỌI giao dịch đến hôm nay (không phụ thuộc tháng đang xem).
     */
    public record PlanningSummary(
            BigDecimal pendingTotal,
            long pendingCount,
            BigDecimal savingsNetInMonth,
            BigDecimal totalSaved,
            BigDecimal goldSpentInMonth,
            BigDecimal loanNetInMonth,
            BigDecimal totalDebt,
            WalletBreakdown wallet) {}

    /**
     * Công thức tiền trong ví (tính đến hôm nay) — số tiền THẬT đang có:
     * balance = income − expense − savingsNet − gold + borrowed − repaid.
     * Tiền vay luôn được giữ là tiền đã vào ví (ngày vay); mỗi lần trả nợ chỉ trừ đúng số đã trả (ngày trả).
     * Khoản sắp chi KHÔNG bị trừ trước vào balance; afterPending = balance − pending (nếu chi hết các khoản đó).
     * months: số dư ví cuối mỗi tháng (vài tháng gần đây + các tháng tới có khoản sắp chi), để thấy tháng nào bị âm.
     */
    public record WalletBreakdown(
            BigDecimal income,
            BigDecimal expense,
            BigDecimal pending,
            BigDecimal savingsNet,
            BigDecimal gold,
            BigDecimal borrowed,
            BigDecimal repaid,
            BigDecimal balance,
            BigDecimal afterPending,
            List<WalletMonth> months) {}

    /**
     * Ví cuối một tháng (month = YYYY-MM).
     * projected = false: số dư thật đến cuối tháng (tháng đã qua).
     * projected = true: dự kiến = tiền đang có − các khoản sắp chi đến hạn tới hết tháng đó (chưa tính thu mới).
     * pendingDue: tổng khoản sắp chi đến hạn trong tháng (tháng hiện tại gồm cả khoản quá hạn).
     */
    public record WalletMonth(String month, BigDecimal pendingDue, BigDecimal endBalance, boolean projected) {}
}
