package Feat.FeatureMe.Entity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A post's licences and paid files, stored inside the post. Only the server
 * sets it, and none of it is sent to clients as-is (the file keys are private
 * S3 objects).
 */
public class SaleListing {

    public static final String PREVIEW_FULL = "FULL";
    public static final String PREVIEW_CLIP = "CLIP";

    /** Licence tier name -> price in US cents, for the tiers on sale */
    private Map<String, Long> prices = new LinkedHashMap<>();

    /** What the public track is: the full song at lower quality, or a 60-second clip */
    private String previewMode = PREVIEW_FULL;

    // Private files under S3Service.PRIVATE_PREFIX. The MP3 is always there; WAV and stems are optional.
    private String mp3Key;
    private String mp3FileName;
    private String wavKey;
    private String wavFileName;
    private String stemsKey;
    private String stemsFileName;

    /** Featured artists' shares of each sale (empty when the author keeps it all) */
    private List<SaleSplit> splits = new ArrayList<>();

    /** Set once the exclusive is bought; the post is then off sale */
    private String exclusiveBuyerId;
    /** When the exclusive was paid for; leases paid after this are refunded */
    private Instant exclusiveSoldAt;
    /** A buyer checking out the exclusive holds it until this time, so two people can't buy it */
    private String exclusiveHoldBuyerId;
    private Instant exclusiveHoldUntil;
    private String exclusiveHoldSessionId;
    /** Taken off sale by FeatureMe: ADMIN (by hand) or BAN (the author was banned); prices are kept for undo */
    private String heldBy;

    public Map<String, Long> getPrices() { return prices; }
    public void setPrices(Map<String, Long> prices) { this.prices = prices == null ? new LinkedHashMap<>() : prices; }
    public String getPreviewMode() { return previewMode; }
    public void setPreviewMode(String previewMode) { this.previewMode = previewMode; }
    public String getMp3Key() { return mp3Key; }
    public void setMp3Key(String mp3Key) { this.mp3Key = mp3Key; }
    public String getMp3FileName() { return mp3FileName; }
    public void setMp3FileName(String mp3FileName) { this.mp3FileName = mp3FileName; }
    public String getWavKey() { return wavKey; }
    public void setWavKey(String wavKey) { this.wavKey = wavKey; }
    public String getWavFileName() { return wavFileName; }
    public void setWavFileName(String wavFileName) { this.wavFileName = wavFileName; }
    public String getStemsKey() { return stemsKey; }
    public void setStemsKey(String stemsKey) { this.stemsKey = stemsKey; }
    public String getStemsFileName() { return stemsFileName; }
    public void setStemsFileName(String stemsFileName) { this.stemsFileName = stemsFileName; }
    public List<SaleSplit> getSplits() { return splits; }
    public void setSplits(List<SaleSplit> splits) { this.splits = splits == null ? new ArrayList<>() : splits; }
    public String getExclusiveBuyerId() { return exclusiveBuyerId; }
    public void setExclusiveBuyerId(String exclusiveBuyerId) { this.exclusiveBuyerId = exclusiveBuyerId; }
    public Instant getExclusiveSoldAt() { return exclusiveSoldAt; }
    public void setExclusiveSoldAt(Instant exclusiveSoldAt) { this.exclusiveSoldAt = exclusiveSoldAt; }
    public String getExclusiveHoldBuyerId() { return exclusiveHoldBuyerId; }
    public void setExclusiveHoldBuyerId(String exclusiveHoldBuyerId) { this.exclusiveHoldBuyerId = exclusiveHoldBuyerId; }
    public Instant getExclusiveHoldUntil() { return exclusiveHoldUntil; }
    public void setExclusiveHoldUntil(Instant exclusiveHoldUntil) { this.exclusiveHoldUntil = exclusiveHoldUntil; }
    public String getExclusiveHoldSessionId() { return exclusiveHoldSessionId; }
    public void setExclusiveHoldSessionId(String exclusiveHoldSessionId) { this.exclusiveHoldSessionId = exclusiveHoldSessionId; }

    public boolean soldExclusively() {
        return exclusiveBuyerId != null;
    }

    public boolean heldByFeatureMe() {
        return heldBy != null;
    }

    public String getHeldBy() { return heldBy; }
    public void setHeldBy(String heldBy) { this.heldBy = heldBy; }

    /** Someone other than this buyer is checking out the exclusive right now */
    public boolean exclusiveHeldByOther(String buyerId, Instant now) {
        return exclusiveHoldBuyerId != null && exclusiveHoldUntil != null && exclusiveHoldUntil.isAfter(now)
            && !exclusiveHoldBuyerId.equals(buyerId);
    }

    /** The cheapest price on sale, in cents (0 if none) */
    public long lowestPriceCents() {
        return prices.values().stream().filter(p -> p != null && p > 0).mapToLong(Long::longValue).min().orElse(0);
    }
}
