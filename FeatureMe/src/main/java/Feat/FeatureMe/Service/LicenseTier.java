package Feat.FeatureMe.Service;

import java.util.List;

/**
 * The licences a creator can sell for a post, cheapest first. Each one says
 * which files the buyer gets and what they may do with the beat. The wording
 * is a standard template; it's shown in the buy box and printed on the
 * licence PDF.
 */
public enum LicenseTier {

    BASIC("Basic lease", List.of(SaleFile.MP3), false, List.of(
        "Use in 1 song",
        "Up to 50,000 streams",
        "Up to 2,000 sales or downloads of your song",
        "1 music video",
        "Non-profit live performances",
        "No radio")),

    PREMIUM("Premium lease", List.of(SaleFile.MP3, SaleFile.WAV), false, List.of(
        "Use in 1 song",
        "Up to 500,000 streams",
        "Up to 10,000 sales or downloads of your song",
        "1 music video",
        "Paid live performances",
        "Radio play on up to 2 stations")),

    STEMS("Stems lease", List.of(SaleFile.MP3, SaleFile.WAV, SaleFile.STEMS), false, List.of(
        "Use in 1 song",
        "Up to 1,000,000 streams",
        "Up to 50,000 sales or downloads of your song",
        "Unlimited music videos",
        "Paid live performances",
        "Unlimited radio play")),

    EXCLUSIVE("Exclusive rights", List.of(SaleFile.MP3, SaleFile.WAV, SaleFile.STEMS), true, List.of(
        "Unlimited use: streams, sales, videos, radio and performances",
        "The beat comes off sale and won't be licensed to anyone else",
        "Leases sold before your purchase stay valid",
        "You may register your song (not the beat alone) with Content ID"));

    /** The files a sale can deliver */
    public enum SaleFile { MP3, WAV, STEMS }

    /** Terms that apply to every licence */
    public static final List<String> COMMON_TERMS = List.of(
        "Credit the producer as \"Prod. by <producer>\" wherever credits appear",
        "Don't resell, share or give away the beat itself",
        "The producer keeps ownership of the beat and their songwriter and publishing share");

    private final String displayName;
    private final List<SaleFile> files;
    private final boolean exclusive;
    private final List<String> terms;

    LicenseTier(String displayName, List<SaleFile> files, boolean exclusive, List<String> terms) {
        this.displayName = displayName;
        this.files = files;
        this.exclusive = exclusive;
        this.terms = terms;
    }

    public String displayName() { return displayName; }

    /** The most this tier can deliver; exclusive only includes WAV and stems if the creator uploaded them */
    public List<SaleFile> files() { return files; }

    public boolean exclusive() { return exclusive; }

    public List<String> terms() { return terms; }

    /** Whether the tier needs the creator to have uploaded a WAV master */
    public boolean needsWav() { return !exclusive && files.contains(SaleFile.WAV); }

    /** Whether the tier needs the creator to have uploaded stems */
    public boolean needsStems() { return !exclusive && files.contains(SaleFile.STEMS); }

    /** Parses a tier name from a client, or null */
    public static LicenseTier parse(String name) {
        if (name == null) return null;
        try {
            return valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
