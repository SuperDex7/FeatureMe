package Feat.FeatureMe.Entity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.DBRef;
import org.springframework.data.mongodb.core.mapping.Document;
import com.fasterxml.jackson.annotation.JsonIgnore;


@Document(collection = "posts")
@CompoundIndexes({
    @CompoundIndex(name = "status_time_idx", def = "{'status': 1, 'time': -1}"),
    @CompoundIndex(name = "status_likes_time_idx", def = "{'status': 1, 'totalLikes': -1, 'time': -1}"),
    @CompoundIndex(name = "genre_status_time_idx", def = "{'genre': 1, 'status': 1, 'time': -1}"),
    @CompoundIndex(name = "author_status_time_idx", def = "{'author.$id': 1, 'status': 1, 'time': -1}")
})
public class Posts {

    @Id
    private String id;
    
    @DBRef(lazy = true)
    @JsonIgnore
    private User author;
    
    private String title;
    private String description;
    @Indexed
    private List<String> features;
    @Indexed
    private List<String> pendingFeatures; // Features awaiting approval
    @Indexed
    private String status = "DRAFT"; // DRAFT, PUBLISHED, PARTIALLY_APPROVED
    @Indexed
    private double price;
    @Indexed
    private boolean freeDownload;
    @Indexed
    private List<String> genre;
    private String music;
    // Comments are now stored in separate PostComment collection
    @Indexed
    private Instant time;
    // Likes are now stored in separate PostLike collection
    // Views are now stored in separate PostView collection
    // Keep totalViews as cached field for performance (will be calculated from PostView collection)
    private int totalViews = 0;
    // Keep totalLikes as cached field for performance (will be calculated from PostLike collection)
    private int totalLikes = 0;
    // Keep totalComments as cached field for performance (will be calculated from PostComment collection)
    private int totalComments = 0;
    // Keep totalDownloads as cached field for performance (will be calculated from PostDownload collection)
    private int totalDownloads = 0;

    // Selling: the licences and private files (server-only, never from or to the client's JSON).
    // price above is the cheapest licence in dollars, for display; music is the public preview.
    @JsonIgnore
    private SaleListing sale;
    // How many licences have been bought (refunds take them back off)
    private int salesCount = 0;

    public Posts() { }

    public Posts(String id, User author, String title, String description, List<String> features, double price, List<String> genre, String music, Instant time, int totalViews, boolean freeDownload) {
        this.id = id;
        this.author = author;
        this.title = title;
        this.description = description;
        this.features = features;
        this.price = price;
        this.pendingFeatures = new ArrayList<>();
        this.status = "PUBLISHED"; // For backward compatibility
        this.genre = genre;
        this.music = music;
        this.time = time;
        this.totalViews = totalViews;
        this.totalLikes = 0; // Initialize with 0 likes
        this.totalComments = 0; // Initialize with 0 comments
        this.freeDownload = freeDownload;
    }
    
    public Posts(String id, User author, String title, String description, List<String> features, double price, List<String> genre, String music, Instant time, int totalViews, int totalLikes, boolean freeDownload) {
        this.id = id;
        this.author = author;
        this.title = title;
        this.description = description;
        this.features = features;
        this.price = price;
        this.pendingFeatures = new ArrayList<>();
        this.status = "PUBLISHED"; // For backward compatibility
        this.genre = genre;
        this.music = music;
        this.time = time;
        this.totalViews = totalViews;
        this.totalLikes = totalLikes;
        this.totalComments = 0; // Initialize with 0 comments
        this.freeDownload = freeDownload;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public User getAuthor() {
        return author;
    }

    public void setAuthor(User author) {
        this.author = author;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public List<String> getFeatures() {
        return features;
    }

    public void setFeatures(List<String> features) {
        this.features = features;
    }
    public double getPrice() {
        return price;
    }
    public void setPrice(double price) {
        this.price = price;
    }

    public List<String> getGenre() {
        return genre;
    }

    public void setGenre(List<String> genre) {
        this.genre = genre;
    }

    public String getMusic() {
        return music;
    }

    public void setMusic(String music) {
        this.music = music;
    }


    public Instant getTime() {
        return time;
    }

    public void setTime(Instant time) {
        this.time = time;
    }



    public int getTotalViews() {
        return totalViews;
    }

    public void setTotalViews(int totalViews) {
        this.totalViews = totalViews;
    }
    
    public int getTotalLikes() {
        return totalLikes;
    }

    public void setTotalLikes(int totalLikes) {
        this.totalLikes = totalLikes;
    }
    
    public int getTotalComments() {
        return totalComments;
    }

    public void setTotalComments(int totalComments) {
        this.totalComments = totalComments;
    }
    
    public int getTotalDownloads() {
        return totalDownloads;
    }

    public void setTotalDownloads(int totalDownloads) {
        this.totalDownloads = totalDownloads;
    }
    
    public List<String> getPendingFeatures() {
        return pendingFeatures;
    }

    public void setPendingFeatures(List<String> pendingFeatures) {
        this.pendingFeatures = pendingFeatures;
    }
    
    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public boolean isFreeDownload() {
        return freeDownload;
    }

    public void setFreeDownload(boolean freeDownload) {
        this.freeDownload = freeDownload;
    }

    public SaleListing getSale() {
        return sale;
    }

    /** Sets the licences; the display price becomes the cheapest one */
    @JsonIgnore
    public void setSale(SaleListing sale) {
        this.sale = sale;
        this.price = sale == null ? 0 : sale.lowestPriceCents() / 100.0;
    }

    public int getSalesCount() {
        return salesCount;
    }

    @JsonIgnore
    public void setSalesCount(int salesCount) {
        this.salesCount = salesCount;
    }

    /** Licences can be bought right now */
    public boolean isForSale() {
        return sale != null && sale.getMp3Key() != null && sale.lowestPriceCents() > 0 && !sale.soldExclusively()
            && !sale.heldByFeatureMe();
    }

    /** FOR_SALE, SOLD_EXCLUSIVE, or null for a normal post */
    public String saleStatus() {
        if (sale == null || sale.getMp3Key() == null) return null;
        if (sale.soldExclusively()) return "SOLD_EXCLUSIVE";
        if (sale.heldByFeatureMe()) return null; // taken off sale by FeatureMe: shown as a normal post
        return sale.lowestPriceCents() > 0 ? "FOR_SALE" : null;
    }
}
