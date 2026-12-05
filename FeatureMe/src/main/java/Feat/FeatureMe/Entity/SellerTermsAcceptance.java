package Feat.FeatureMe.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A creator agreeing to one version of the seller terms. One per creator per
 * version, never changed, so there's a record of every version they agreed to.
 */
@Document(collection = "seller_terms_acceptances")
public class SellerTermsAcceptance {

    @Id
    private String id;
    private String userId;
    private String userName;
    private String version;
    private Instant acceptedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    public Instant getAcceptedAt() { return acceptedAt; }
    public void setAcceptedAt(Instant acceptedAt) { this.acceptedAt = acceptedAt; }
}
