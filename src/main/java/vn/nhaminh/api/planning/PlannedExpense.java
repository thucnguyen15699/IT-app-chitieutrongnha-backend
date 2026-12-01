package vn.nhaminh.api.planning;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import vn.nhaminh.api.family.Family;
import vn.nhaminh.api.loan.Loan;
import vn.nhaminh.api.loan.LoanRepayment;
import vn.nhaminh.api.transaction.ExpenseCategory;
import vn.nhaminh.api.transaction.FamilyTransaction;
import vn.nhaminh.api.transaction.SpendingTarget;
import vn.nhaminh.api.user.User;

/**
 * Khoản đã biết trước sẽ phải chi trong tương lai (học phí, tiền nhà, đám cưới...).
 * Có hai loại:
 * - Chi tiêu thường: có danh mục chi; khi "Đã chi" thì tạo giao dịch chi.
 * - Trả nợ: gắn với một khoản vay; khi "Đã trả" thì ghi một lần trả nợ vào khoản vay đó (tổng nợ giảm).
 */
@Entity
@Table(name = "planned_expenses")
public class PlannedExpense {
    public enum Status { PENDING, PAID }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "family_id", nullable = false)
    private Family family;

    /** Danh mục chi; để trống với khoản trả nợ. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private ExpenseCategory category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_id")
    private SpendingTarget target;

    /** Khoản vay sẽ trả; có giá trị thì đây là khoản trả nợ. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loan_id")
    private Loan loan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(length = 500, nullable = false)
    private String description;

    @Column(name = "due_on", nullable = false)
    private LocalDate dueOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    /** Giao dịch chi thật được tạo ra khi bấm "Đã chi". */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paid_transaction_id")
    private FamilyTransaction paidTransaction;

    /** Lần trả nợ được ghi vào khoản vay khi bấm "Đã trả" (chỉ với khoản trả nợ). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paid_repayment_id")
    private LoanRepayment paidRepayment;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected PlannedExpense() {}

    /** Khoản chi tiêu thường. */
    public PlannedExpense(
            Family family,
            ExpenseCategory category,
            SpendingTarget target,
            User createdBy,
            BigDecimal amount,
            String description,
            LocalDate dueOn) {
        this(family, category, target, null, createdBy, amount, description, dueOn);
    }

    /** loan khác null → khoản trả nợ (danh mục, đối tượng bị bỏ qua). */
    public PlannedExpense(
            Family family,
            ExpenseCategory category,
            SpendingTarget target,
            Loan loan,
            User createdBy,
            BigDecimal amount,
            String description,
            LocalDate dueOn) {
        this.family = family;
        this.createdBy = createdBy;
        this.status = Status.PENDING;
        this.createdAt = Instant.now();
        update(category, target, loan, amount, description, dueOn);
    }

    public void update(ExpenseCategory category, SpendingTarget target, BigDecimal amount, String description, LocalDate dueOn) {
        update(category, target, null, amount, description, dueOn);
    }

    public void update(
            ExpenseCategory category, SpendingTarget target, Loan loan, BigDecimal amount, String description, LocalDate dueOn) {
        this.loan = loan;
        this.category = loan == null ? category : null;
        this.target = loan == null ? target : null;
        this.amount = amount;
        this.description = description;
        this.dueOn = dueOn;
    }

    public void markPaid(FamilyTransaction transaction) {
        this.status = Status.PAID;
        this.paidTransaction = transaction;
    }

    public void markRepaid(LoanRepayment repayment) {
        this.status = Status.PAID;
        this.paidRepayment = repayment;
    }

    public boolean isLoanRepayment() { return loan != null; }

    public Long getId() { return id; }
    public Family getFamily() { return family; }
    public ExpenseCategory getCategory() { return category; }
    public SpendingTarget getTarget() { return target; }
    public Loan getLoan() { return loan; }
    public BigDecimal getAmount() { return amount; }
    public String getDescription() { return description; }
    public LocalDate getDueOn() { return dueOn; }
    public Status getStatus() { return status; }
    public User getCreatedBy() { return createdBy; }
}
