package Feat.FeatureMe.Entity;

import java.util.ArrayList;
import java.util.List;

/**
 * The exact wording of a licence, saved on each purchase when it's recorded.
 * The licence PDF is printed from this copy, so changing the template later
 * never changes what earlier buyers agreed to.
 */
public class LicenseText {

    private String version;
    private String name;
    private boolean exclusive;
    private String intro;
    private List<String> terms = new ArrayList<>();
    private String closing;

    public LicenseText() { }

    public LicenseText(String version, String name, boolean exclusive, String intro, List<String> terms, String closing) {
        this.version = version;
        this.name = name;
        this.exclusive = exclusive;
        this.intro = intro;
        this.terms = new ArrayList<>(terms);
        this.closing = closing;
    }

    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public boolean isExclusive() { return exclusive; }
    public void setExclusive(boolean exclusive) { this.exclusive = exclusive; }
    public String getIntro() { return intro; }
    public void setIntro(String intro) { this.intro = intro; }
    public List<String> getTerms() { return terms; }
    public void setTerms(List<String> terms) { this.terms = terms == null ? new ArrayList<>() : terms; }
    public String getClosing() { return closing; }
    public void setClosing(String closing) { this.closing = closing; }
}
