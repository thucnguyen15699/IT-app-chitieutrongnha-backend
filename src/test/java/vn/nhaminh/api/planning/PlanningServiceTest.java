package vn.nhaminh.api.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import vn.nhaminh.api.family.CurrentFamilyService;
import vn.nhaminh.api.family.Family;
import vn.nhaminh.api.planning.PlanningDtos.ContributionRequest;
import vn.nhaminh.api.planning.PlanningDtos.PlannedExpenseRequest;
import vn.nhaminh.api.transaction.ExpenseCategory;
import vn.nhaminh.api.transaction.ExpenseCategoryRepository;
import vn.nhaminh.api.transaction.FamilyTransaction;
import vn.nhaminh.api.transaction.FamilyTransactionRepository;
import vn.nhaminh.api.transaction.SpendingTargetRepository;
import vn.nhaminh.api.transaction.TransactionDtos.TransactionRequest;
import vn.nhaminh.api.transaction.TransactionDtos.TransactionView;
import vn.nhaminh.api.transaction.TransactionService;
import vn.nhaminh.api.transaction.TransactionType;
import vn.nhaminh.api.user.User;

@ExtendWith(MockitoExtension.class)
class PlanningServiceTest {
    @Mock private CurrentFamilyService currentFamily;
    @Mock private PlannedExpenseRepository plannedRepository;
    @Mock private SavingsGoalRepository goalRepository;
    @Mock private SavingsContributionRepository contributionRepository;
    @Mock private ExpenseCategoryRepository categoryRepository;
    @Mock private SpendingTargetRepository targetRepository;
    @Mock private FamilyTransactionRepository transactionRepository;
    @Mock private TransactionService transactionService;
    @Mock private GoldPurchaseRepository goldPurchaseRepository;
    @Mock private vn.nhaminh.api.loan.LoanRepository loanRepository;
    @Mock private vn.nhaminh.api.loan.LoanRepaymentRepository loanRepaymentRepository;
    @Mock private vn.nhaminh.api.loan.LoanService loanService;
    @InjectMocks private PlanningService planningService;

    private final User user = new User("member", "Member", null, null, "encoded", true);
    private final Family family = new Family("Nhà mình");

    @Test
    void rejectsIncomeCategoryForPlannedExpense() {
        when(currentFamily.findUser("member")).thenReturn(user);
        when(currentFamily.findFamily(user)).thenReturn(family);
        when(categoryRepository.findWithFamilyById(1L))
                .thenReturn(Optional.of(new ExpenseCategory(null, "Lương", TransactionType.INCOME)));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> planningService.createPlanned("member", new PlannedExpenseRequest(
                        1L, null, new BigDecimal("5000000"), "Học phí", LocalDate.now().plusMonths(1))));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    @Test
    void payingPlannedExpenseCreatesTodayTransactionAndMarksPaid() {
        ExpenseCategory education = org.mockito.Mockito.mock(ExpenseCategory.class);
        when(education.getId()).thenReturn(6L);
        PlannedExpense planned = new PlannedExpense(
                family, education, null, user, new BigDecimal("5000000"), "Học phí kỳ 2", LocalDate.now().plusDays(10));
        when(currentFamily.findFamily("member")).thenReturn(family);
        when(plannedRepository.findByIdAndFamily_Id(3L, null)).thenReturn(Optional.of(planned));
        TransactionView created = new TransactionView(
                99L, TransactionType.EXPENSE, 6L, "Giáo dục", null, "Cả nhà",
                new BigDecimal("5000000"), "Học phí kỳ 2", LocalDate.now());
        when(transactionService.create(eq("member"), any(TransactionRequest.class))).thenReturn(created);
        when(transactionRepository.getReferenceById(99L)).thenReturn(org.mockito.Mockito.mock(FamilyTransaction.class));

        var result = planningService.payPlanned("member", 3L);

        assertEquals(null, result.loanId());
        assertEquals(PlannedExpense.Status.PAID, planned.getStatus());
        verify(transactionService).create(eq("member"), eq(new TransactionRequest(
                TransactionType.EXPENSE, 6L, new BigDecimal("5000000"), "Học phí kỳ 2", LocalDate.now(), null)));

        // Chi lần thứ hai thì bị chặn.
        ResponseStatusException again = assertThrows(ResponseStatusException.class,
                () -> planningService.payPlanned("member", 3L));
        assertEquals(HttpStatus.CONFLICT, again.getStatusCode());
    }

    @Test
    void payingLoanRepaymentRecordsRepaymentOnThatLoanInsteadOfExpense() {
        vn.nhaminh.api.loan.Loan loan = org.mockito.Mockito.mock(vn.nhaminh.api.loan.Loan.class);
        when(loan.getId()).thenReturn(8L);
        when(loan.getLenderName()).thenReturn("Bố mẹ");
        PlannedExpense planned = new PlannedExpense(
                family, null, null, loan, user, new BigDecimal("1000000"), "Trả nợ bố mẹ tháng 12", LocalDate.now().plusDays(3));
        when(currentFamily.findFamily("member")).thenReturn(family);
        when(currentFamily.findUser("member")).thenReturn(user);
        when(plannedRepository.findByIdAndFamily_Id(4L, null)).thenReturn(Optional.of(planned));
        when(loanService.recordRepayment(user, loan, new BigDecimal("1000000"), LocalDate.now(), "Trả nợ bố mẹ tháng 12"))
                .thenReturn(org.mockito.Mockito.mock(vn.nhaminh.api.loan.LoanRepayment.class));

        var result = planningService.payPlanned("member", 4L);

        assertEquals(8L, result.loanId());
        assertEquals("Bố mẹ", result.loanName());
        assertEquals(PlannedExpense.Status.PAID, planned.getStatus());
        verify(transactionService, never()).create(any(), any());
    }

    @Test
    void cannotScheduleMoreThanUnscheduledDebt() {
        vn.nhaminh.api.loan.Loan loan = org.mockito.Mockito.mock(vn.nhaminh.api.loan.Loan.class);
        when(loan.getId()).thenReturn(8L);
        when(loan.getBorrowedOn()).thenReturn(LocalDate.now().minusMonths(1));
        when(currentFamily.findUser("member")).thenReturn(user);
        when(currentFamily.findFamily(user)).thenReturn(family);
        when(loanService.findLoan(family, 8L)).thenReturn(loan);
        // Còn nợ 3tr, đã lên lịch trả 2,5tr → chỉ được lên lịch thêm 500k.
        when(loanService.remainingOf(loan)).thenReturn(new BigDecimal("3000000"));
        when(plannedRepository.sumPendingByLoan(8L, -1L)).thenReturn(new BigDecimal("2500000"));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> planningService.createPlanned("member", new PlannedExpenseRequest(
                        null, null, new BigDecimal("1000000"), "Trả nợ", LocalDate.now().plusDays(5), 8L)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(plannedRepository, never()).save(any());
    }

    @Test
    void cannotWithdrawMoreThanSaved() {
        SavingsGoal goal = org.mockito.Mockito.mock(SavingsGoal.class);
        when(goal.getId()).thenReturn(5L);
        when(currentFamily.findUser("member")).thenReturn(user);
        when(currentFamily.findFamily(user)).thenReturn(family);
        when(goalRepository.findByIdAndFamily_Id(5L, null)).thenReturn(Optional.of(goal));
        when(contributionRepository.sumByGoalAndType(5L, SavingsContribution.Type.DEPOSIT)).thenReturn(new BigDecimal("1000000"));
        when(contributionRepository.sumByGoalAndType(5L, SavingsContribution.Type.WITHDRAW)).thenReturn(BigDecimal.ZERO);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> planningService.addContribution("member", 5L, new ContributionRequest(
                        SavingsContribution.Type.WITHDRAW, new BigDecimal("2000000"), LocalDate.now(), null)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        verify(contributionRepository, never()).save(any());
    }

    @Test
    void summaryNetsDepositsAgainstWithdrawalsInMonth() {
        when(currentFamily.findFamily("member")).thenReturn(family);
        when(contributionRepository.sumByFamilyTypeAndPeriod(eq(null), eq(SavingsContribution.Type.DEPOSIT), any(), any()))
                .thenReturn(new BigDecimal("3000000"));
        when(contributionRepository.sumByFamilyTypeAndPeriod(eq(null), eq(SavingsContribution.Type.WITHDRAW), any(), any()))
                .thenReturn(new BigDecimal("500000"));
        when(contributionRepository.sumByGoalAndType((Long) null)).thenReturn(List.of(
                new Object[] {1L, SavingsContribution.Type.DEPOSIT, new BigDecimal("8000000")},
                new Object[] {1L, SavingsContribution.Type.WITHDRAW, new BigDecimal("500000")}));
        when(plannedRepository.sumByFamilyAndStatus(null, PlannedExpense.Status.PENDING)).thenReturn(new BigDecimal("7000000"));
        when(plannedRepository.countByFamily_IdAndStatus(null, PlannedExpense.Status.PENDING)).thenReturn(2L);
        when(goldPurchaseRepository.sumCostInPeriod(eq(null), any(), any())).thenReturn(new BigDecimal("30000000"));
        // Tháng này: vay 5tr, trả 2tr. Tổng cả thời gian: vay 8tr, trả 3tr → còn nợ 5tr.
        when(loanRepository.sumBorrowedInPeriod(eq(null), any(), any())).thenReturn(new BigDecimal("5000000"));
        when(loanRepaymentRepository.sumRepaidInPeriod(eq(null), any(), any())).thenReturn(new BigDecimal("2000000"));
        when(loanRepository.sumBorrowed(null)).thenReturn(new BigDecimal("8000000"));
        when(loanRepaymentRepository.sumRepaid(null)).thenReturn(new BigDecimal("3000000"));
        // Đến hôm nay: thu 20tr, chi 12tr, gửi 1tr, vàng 0, vay 3tr, trả 1tr → ví đang có 9tr.
        // Sắp chi 7tr không bị trừ trước: nếu chi hết thì còn 2tr.
        when(transactionRepository.sumByTypeBefore(eq(null), eq(TransactionType.INCOME), any())).thenReturn(new BigDecimal("20000000"));
        when(transactionRepository.sumByTypeBefore(eq(null), eq(TransactionType.EXPENSE), any())).thenReturn(new BigDecimal("12000000"));
        when(contributionRepository.sumByFamilyTypeBefore(eq(null), eq(SavingsContribution.Type.DEPOSIT), any())).thenReturn(new BigDecimal("1000000"));
        when(contributionRepository.sumByFamilyTypeBefore(eq(null), eq(SavingsContribution.Type.WITHDRAW), any())).thenReturn(BigDecimal.ZERO);
        when(goldPurchaseRepository.sumCostBefore(eq(null), any())).thenReturn(BigDecimal.ZERO);
        when(loanRepository.sumBorrowedBefore(eq(null), any())).thenReturn(new BigDecimal("3000000"));
        when(loanRepaymentRepository.sumRepaidBefore(eq(null), any())).thenReturn(new BigDecimal("1000000"));

        var summary = planningService.summary("member", "2026-11");

        assertEquals(new BigDecimal("3000000"), summary.loanNetInMonth());
        assertEquals(new BigDecimal("5000000"), summary.totalDebt());
        assertEquals(new BigDecimal("9000000"), summary.wallet().balance());
        assertEquals(new BigDecimal("7000000"), summary.wallet().pending());
        assertEquals(new BigDecimal("2000000"), summary.wallet().afterPending());

        assertEquals(new BigDecimal("7000000"), summary.pendingTotal());
        assertEquals(2L, summary.pendingCount());
        assertEquals(new BigDecimal("2500000"), summary.savingsNetInMonth());
        assertEquals(new BigDecimal("7500000"), summary.totalSaved());
        assertEquals(new BigDecimal("30000000"), summary.goldSpentInMonth());
    }

    @Test
    void walletKeepsBorrowedMoneyAfterRepayingAndShowsNegativeMonths() {
        when(currentFamily.findFamily("member")).thenReturn(family);
        when(contributionRepository.sumByFamilyTypeAndPeriod(eq(null), any(), any(), any())).thenReturn(BigDecimal.ZERO);
        when(contributionRepository.sumByGoalAndType((Long) null)).thenReturn(List.of());
        when(plannedRepository.sumByFamilyAndStatus(null, PlannedExpense.Status.PENDING)).thenReturn(new BigDecimal("11000000"));
        when(goldPurchaseRepository.sumCostInPeriod(eq(null), any(), any())).thenReturn(BigDecimal.ZERO);
        when(loanRepository.sumBorrowedInPeriod(eq(null), any(), any())).thenReturn(BigDecimal.ZERO);
        when(loanRepaymentRepository.sumRepaidInPeriod(eq(null), any(), any())).thenReturn(BigDecimal.ZERO);
        when(loanRepository.sumBorrowed(null)).thenReturn(new BigDecimal("12000000"));
        when(loanRepaymentRepository.sumRepaid(null)).thenReturn(new BigDecimal("6000000"));
        // Thu 10tr, chi 8tr, vay 12tr, đã trả 6tr → ví đang có 8tr (khoản vay 12tr vẫn được tính).
        when(transactionRepository.sumByTypeBefore(eq(null), eq(TransactionType.INCOME), any())).thenReturn(new BigDecimal("10000000"));
        when(transactionRepository.sumByTypeBefore(eq(null), eq(TransactionType.EXPENSE), any())).thenReturn(new BigDecimal("8000000"));
        when(contributionRepository.sumByFamilyTypeBefore(eq(null), any(), any())).thenReturn(BigDecimal.ZERO);
        when(goldPurchaseRepository.sumCostBefore(eq(null), any())).thenReturn(BigDecimal.ZERO);
        when(loanRepository.sumBorrowedBefore(eq(null), any())).thenReturn(new BigDecimal("12000000"));
        when(loanRepaymentRepository.sumRepaidBefore(eq(null), any())).thenReturn(new BigDecimal("6000000"));
        // Tháng sau trả nợ nốt 6tr, tháng sau nữa phải chi 5tr → tháng sau nữa ví âm 3tr.
        LocalDate nextMonth = LocalDate.now().plusMonths(1).withDayOfMonth(5);
        when(plannedRepository.findByFamilyAndStatus(null, PlannedExpense.Status.PENDING)).thenReturn(List.of(
                new PlannedExpense(family, null, null, org.mockito.Mockito.mock(vn.nhaminh.api.loan.Loan.class), user,
                        new BigDecimal("6000000"), "Trả nốt", nextMonth),
                new PlannedExpense(family, null, null, user, new BigDecimal("5000000"), "Học phí", nextMonth.plusMonths(1))));

        var wallet = planningService.summary("member", null).wallet();

        assertEquals(new BigDecimal("8000000"), wallet.balance());
        assertEquals(new BigDecimal("-3000000"), wallet.afterPending());
        var months = wallet.months();
        var last3 = months.subList(months.size() - 3, months.size());
        assertEquals(java.time.YearMonth.now().toString(), last3.get(0).month());
        assertEquals(new BigDecimal("8000000"), last3.get(0).endBalance());
        assertEquals(new BigDecimal("2000000"), last3.get(1).endBalance());
        assertEquals(new BigDecimal("-3000000"), last3.get(2).endBalance());
        assertEquals(true, last3.get(2).projected());
        // Tháng đã qua: số dư thật (ở đây dữ liệu giả như nhau nên cũng là 8tr).
        assertEquals(false, months.get(0).projected());
    }
}
