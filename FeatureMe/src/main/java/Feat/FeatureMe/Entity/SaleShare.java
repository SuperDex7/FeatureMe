package Feat.FeatureMe.Entity;

/** One person's part of a split sale, and the Stripe transfer that paid it */
public class SaleShare {

    private String userId;
    private String userName;
    private String accountId;
    private long cents;
    private String transferId;
    /** The transfer was taken back (refund or lost dispute) */
    private boolean reversed;

    public SaleShare() { }

    public SaleShare(String userId, String userName, String accountId, long cents) {
        this.userId = userId;
        this.userName = userName;
        this.accountId = accountId;
        this.cents = cents;
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }
    public long getCents() { return cents; }
    public void setCents(long cents) { this.cents = cents; }
    public String getTransferId() { return transferId; }
    public void setTransferId(String transferId) { this.transferId = transferId; }
    public boolean isReversed() { return reversed; }
    public void setReversed(boolean reversed) { this.reversed = reversed; }
}
