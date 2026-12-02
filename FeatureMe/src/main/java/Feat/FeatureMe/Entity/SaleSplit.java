package Feat.FeatureMe.Entity;

import java.time.Instant;

/**
 * A featured artist's share of what a post's author earns from each sale.
 * Set when the post is made and shown before they accept; there's no way to
 * change it afterwards.
 */
public class SaleSplit {

    private String userId;
    private String userName;
    /** Whole percent of the author's earnings (after FeatureMe's cut) */
    private int percent;
    /** When they accepted the feature request, which agrees to the percent */
    private Instant acceptedAt;

    public SaleSplit() { }

    public SaleSplit(String userId, String userName, int percent) {
        this.userId = userId;
        this.userName = userName;
        this.percent = percent;
    }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public int getPercent() { return percent; }
    public void setPercent(int percent) { this.percent = percent; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public void setAcceptedAt(Instant acceptedAt) { this.acceptedAt = acceptedAt; }
}
