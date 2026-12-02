import { useEffect, useMemo, useRef, useState } from "react";
import Header from "../Components/Header";
import Footer from "../Components/Footer";
import Icon from "../Components/ui/Icon";
import PlusBadge from "../Components/ui/PlusBadge";
import UserPicker from "../Components/ui/UserPicker";
import SellerTerms from "../Components/SellerTerms";
import api, { getCurrentUser } from "../services/AuthService";
import { formatCents, getSellerStatus } from "../services/SalesService";
import { POST_TYPES, MUSIC_GENRES } from "../constants/genres";
import { bannerStyle } from "../utils/banner";
import "../Styling/CreatePostPage.css";

const DEFAULT_AVATAR = "/dpp.jpg";
const TITLE_MAX = 50;
const DESCRIPTION_MAX = 300;

// What each plan can upload. The server checks this too.
const UPLOAD_RULES = {
  USERPLUS: { extensions: ["mp3", "wav"], maxMB: 90, accept: ".mp3,.wav,audio/mpeg,audio/wav", label: "MP3 or WAV, up to 90 MB" },
  USER: { extensions: ["mp3"], maxMB: 15, accept: ".mp3,audio/mpeg", label: "MP3, up to 15 MB" },
};

// Selling: one master upload on any plan (the server makes the preview and MP3 from it), plus optional stems.
const SALE_MASTER = { extensions: ["wav", "mp3"], maxMB: 150, accept: ".wav,.mp3,audio/wav,audio/mpeg", label: "WAV (best) or MP3, up to 150 MB", sizeNote: "Songs for sale can be up to 150 MB." };
const STEMS_FILE = { maxMB: 250 };

// Licences a creator can sell, cheapest first. The server holds the full terms.
const TIERS = [
  { id: "BASIC", name: "Basic lease", files: "MP3", detail: "Up to 50,000 streams", price: "25", on: true },
  { id: "PREMIUM", name: "Premium lease", files: "MP3 + WAV", detail: "Up to 500,000 streams, radio", price: "50", on: true, needsWav: true },
  { id: "STEMS", name: "Stems lease", files: "MP3 + WAV + stems", detail: "Up to 1,000,000 streams", price: "100", on: false, needsWav: true, needsStems: true },
  { id: "EXCLUSIVE", name: "Exclusive rights", files: "Every file you upload", detail: "Unlimited use. The beat comes off sale.", price: "500", on: true },
];

function formatSize(bytes) {
  return bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

function checkFile(file, rules) {
  const extension = file.name.includes(".") ? file.name.split(".").pop().toLowerCase() : "";
  if (!rules.extensions.includes(extension)) {
    return rules.extensions.length > 1
      ? "That file type isn't supported. Upload an MP3 or WAV."
      : "Free accounts can upload MP3 files. Get Plus to upload WAV.";
  }
  if (file.size > rules.maxMB * 1024 * 1024) {
    return `That file is ${formatSize(file.size)}. ${rules.sizeNote || `The limit on your plan is ${rules.maxMB} MB.`}`;
  }
  return null;
}

function CreatePost() {
  const [currentUser, setCurrentUser] = useState(null);
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [tags, setTags] = useState([]);
  const [features, setFeatures] = useState([]);
  // "none" | "free" | "sell"
  const [downloadMode, setDownloadMode] = useState("none");
  const freeDownload = downloadMode === "free";
  const selling = downloadMode === "sell";
  const [tiers, setTiers] = useState(() => Object.fromEntries(TIERS.map((t) => [t.id, { on: t.on, price: t.price }])));
  const [preview, setPreview] = useState("FULL"); // FULL | CLIP
  const [stems, setStems] = useState(null);
  const [splits, setSplits] = useState({}); // featured artist -> percent of your earnings
  const [seller, setSeller] = useState(null); // payout setup; null while loading or unavailable
  const [file, setFile] = useState(null);
  const [dragging, setDragging] = useState(false);
  const [errors, setErrors] = useState({});
  const [submitting, setSubmitting] = useState(false);
  const [progress, setProgress] = useState(0);
  const [submitError, setSubmitError] = useState(null);

  const fileInputRef = useRef(null);
  const stemsInputRef = useRef(null);
  const saleRef = useRef(null);
  const titleRef = useRef(null);
  const trackRef = useRef(null);
  const tagsRef = useRef(null);
  const doneRef = useRef(false);

  useEffect(() => {
    getCurrentUser().then(setCurrentUser);
    getSellerStatus().then(setSeller).catch(() => setSeller(null));
  }, []);

  const minPrice = (seller?.minPriceCents ?? 300) / 100;
  const maxPrice = (seller?.maxPriceCents ?? 500000) / 100;
  const feePercent = seller?.platformFeePercent ?? 15;
  const isWavMaster = Boolean(file && /\.wav$/i.test(file.name));
  const tierRows = TIERS.map((t) => {
    const state = tiers[t.id];
    const cents = Math.round(Number(state.price) * 100);
    const valid = state.price !== "" && Number.isFinite(Number(state.price)) && cents >= minPrice * 100 && cents <= maxPrice * 100;
    const blocked = (t.needsWav && file && !isWavMaster) ? "Needs a WAV upload" : null;
    return { ...t, ...state, cents, valid, blocked, active: state.on && !blocked, share: valid ? cents - Math.round((cents * feePercent) / 100) : 0 };
  });
  const activeTiers = tierRows.filter((t) => t.active);
  const lowestCents = activeTiers.filter((t) => t.valid).reduce((min, t) => Math.min(min, t.cents), Infinity);
  const splitOf = (userName) => splits[userName] || 0;
  const splitTotal = features.reduce((sum, u) => sum + splitOf(u.userName), 0);
  // Same rounding as the server: artists round down, the rest is yours
  const splitCents = (share, percent) => Math.floor((share * percent) / 100);
  const ownCents = (share) => share - features.reduce((sum, u) => sum + splitCents(share, splitOf(u.userName)), 0);
  const splitTiers = activeTiers.filter((t) => t.valid);
  const stemsNeeded = activeTiers.some((t) => t.needsStems);
  const setTier = (id, change) => {
    setTiers((prev) => ({ ...prev, [id]: { ...prev[id], ...change } }));
    clearError("sale");
  };

  const chooseStems = (picked) => {
    if (!picked) return;
    if (!/\.zip$/i.test(picked.name)) {
      setErrors((prev) => ({ ...prev, sale: "Stems must be a ZIP file." }));
      return;
    }
    if (picked.size > STEMS_FILE.maxMB * 1024 * 1024) {
      setErrors((prev) => ({ ...prev, sale: `That ZIP is ${formatSize(picked.size)}. Stems can be up to ${STEMS_FILE.maxMB} MB.` }));
      return;
    }
    setStems(picked);
    clearError("sale");
  };

  const rules = selling ? SALE_MASTER : (UPLOAD_RULES[currentUser?.role] || UPLOAD_RULES.USER);
  const isPlus = currentUser?.role === "USERPLUS";
  const previewUrl = useMemo(() => (file ? URL.createObjectURL(file) : null), [file]);
  useEffect(() => () => { if (previewUrl) URL.revokeObjectURL(previewUrl); }, [previewUrl]);

  // Warn before leaving with unsaved work
  const dirty = Boolean(file || title.trim() || description.trim() || tags.length || features.length);
  useEffect(() => {
    if (!dirty) return undefined;
    const warn = (event) => {
      if (doneRef.current) return;
      event.preventDefault();
      event.returnValue = "";
    };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [dirty]);

  const clearError = (key) => setErrors((prev) => (prev[key] ? { ...prev, [key]: null } : prev));

  const chooseFile = (picked) => {
    if (!picked) return;
    const problem = checkFile(picked, rules);
    if (problem) {
      setErrors((prev) => ({ ...prev, file: problem }));
      return;
    }
    setFile(picked);
    clearError("file");
  };

  const handleDrop = (event) => {
    event.preventDefault();
    setDragging(false);
    chooseFile(event.dataTransfer.files?.[0]);
  };

  const toggleTag = (tag) => {
    setTags((prev) => (prev.includes(tag) ? prev.filter((t) => t !== tag) : [...prev, tag]));
    clearError("tags");
  };

  const toggleFeature = (user) => {
    // Adding someone again starts them at 0%
    setSplits((prev) => ({ ...prev, [user.userName]: 0 }));
    setFeatures((prev) => (
      prev.some((u) => u.userName === user.userName)
        ? prev.filter((u) => u.userName !== user.userName)
        : [...prev, user]
    ));
  };

  const missing = [];
  if (!file) missing.push("Add your track");
  if (!title.trim()) missing.push("Give it a title");
  if (tags.length === 0) missing.push("Pick at least one tag");
  if (selling && !seller?.ready) missing.push("Set up payouts to sell");
  else if (selling && !seller.termsAccepted) missing.push("Agree to the seller terms");
  else if (selling && activeTiers.length === 0) missing.push("Pick a licence to sell");
  else if (selling && activeTiers.some((t) => !t.valid)) missing.push("Fix the licence prices");
  else if (selling && stemsNeeded && !stems) missing.push("Add the stems ZIP");

  const handleSubmit = async (event) => {
    event.preventDefault();
    if (submitting) return;

    const nextErrors = {};
    if (!file) nextErrors.file = "Add an audio file to post.";
    else if (checkFile(file, rules)) nextErrors.file = checkFile(file, rules); // e.g. switched away from selling
    if (!title.trim()) nextErrors.title = "Give your track a title.";
    if (tags.length === 0) nextErrors.tags = "Pick at least one tag so people can find it.";
    if (selling) {
      if (!seller?.ready) nextErrors.sale = "Set up payouts before selling, or choose another download option.";
      else if (!seller.termsAccepted) nextErrors.sale = "Agree to the seller terms before selling.";
      else if (activeTiers.length === 0) nextErrors.sale = "Pick at least one licence to sell.";
      else if (activeTiers.some((t) => !t.valid)) nextErrors.sale = `Licence prices must be between ${formatCents(minPrice * 100)} and ${formatCents(maxPrice * 100)}.`;
      else if (stemsNeeded && !stems) nextErrors.sale = "Add the stems ZIP for the Stems lease, or untick it.";
    }
    setErrors(nextErrors);
    if (nextErrors.file) { trackRef.current?.scrollIntoView({ behavior: "smooth", block: "center" }); return; }
    if (nextErrors.title) { titleRef.current?.focus(); return; }
    if (nextErrors.tags) { tagsRef.current?.scrollIntoView({ behavior: "smooth", block: "center" }); return; }
    if (nextErrors.sale) { saleRef.current?.scrollIntoView({ behavior: "smooth", block: "center" }); return; }

    const formData = new FormData();
    formData.append("post", JSON.stringify({
      title: title.trim(),
      description: description.trim(),
      features: features.map((u) => u.userName),
      genre: tags,
      music: "",
      freeDownload,
    }));
    formData.append("file", file);
    if (selling) {
      formData.append("listing", JSON.stringify({
        prices: Object.fromEntries(activeTiers.map((t) => [t.id, t.cents / 100])),
        preview,
        splits: Object.fromEntries(features.filter((u) => splitOf(u.userName) > 0).map((u) => [u.userName, splitOf(u.userName)])),
      }));
      // Stems go to the Stems lease and the exclusive
      if (stems && (stemsNeeded || activeTiers.some((t) => t.id === "EXCLUSIVE"))) formData.append("stems", stems);
    }

    setSubmitting(true);
    setSubmitError(null);
    setProgress(0);
    try {
      const { data } = await api.post("/posts/create", formData, {
        headers: { "Content-Type": "multipart/form-data" },
        timeout: 0, // big WAVs on slow connections can take a while
        onUploadProgress: (e) => { if (e.total) setProgress(Math.round((e.loaded / e.total) * 100)); },
      });
      doneRef.current = true;
      window.location.href = data?.id ? `/post/${data.id}` : "/feed";
    } catch (err) {
      console.error("Upload failed:", err);
      const data = err.response?.data;
      const message = data?.error || (typeof data === "string" && data.length < 200 ? data : null);
      setSubmitError(message || (err.response ? "The upload failed. Try again." : "Couldn't reach the server. Check your connection and try again."));
      setSubmitting(false);
    }
  };

  const typeTags = tags.filter((t) => POST_TYPES.includes(t));
  const genreTags = tags.filter((t) => !POST_TYPES.includes(t));

  return (
    <div className="fm-page">
      <Header />

      <main className="fm-page__main">
        <form className="fm-create" onSubmit={handleSubmit} noValidate>
          <div className="fm-create__intro">
            <h1 className="fm-create__title">New post</h1>
            <p className="fm-create__subtitle">Share a track, beat or loop, and invite other artists to feature on it.</p>
          </div>

          <div className="fm-create__layout">
            <div className="fm-create__main">
              {/* Track */}
              <section className="fm-card fm-create__section" aria-labelledby="fm-create-track" ref={trackRef}>
                <h2 id="fm-create-track" className="fm-create__section-title"><span>1</span>Your track</h2>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept={rules.accept}
                  hidden
                  onChange={(e) => { chooseFile(e.target.files?.[0]); e.target.value = ""; }}
                />
                {file ? (
                  <div className="fm-create__file">
                    <span className="fm-create__file-icon"><Icon name="music" /></span>
                    <span className="fm-create__file-meta">
                      <span className="fm-create__file-name">{file.name}</span>
                      <span className="fm-create__muted">{formatSize(file.size)}</span>
                    </span>
                    <button type="button" className="fm-btn fm-btn--secondary" onClick={() => fileInputRef.current?.click()} disabled={submitting}>Replace</button>
                    <button type="button" className="fm-icon-btn" onClick={() => setFile(null)} disabled={submitting} aria-label="Remove file">
                      <Icon name="close" />
                    </button>
                    {previewUrl && <audio className="fm-create__audio" controls preload="metadata" src={previewUrl} aria-label="Preview your track" />}
                  </div>
                ) : (
                  <button
                    type="button"
                    className={`fm-create__drop${dragging ? " is-dragging" : ""}${errors.file ? " has-error" : ""}`}
                    onClick={() => fileInputRef.current?.click()}
                    onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
                    onDragLeave={() => setDragging(false)}
                    onDrop={handleDrop}
                    aria-describedby={errors.file ? "fm-create-file-error" : undefined}
                  >
                    <span className="fm-create__drop-icon"><Icon name="music" size={28} /></span>
                    <span className="fm-create__drop-title">Drop your audio file here, or click to choose</span>
                    <span className="fm-create__muted">{rules.label}</span>
                  </button>
                )}
                {errors.file && <p id="fm-create-file-error" className="fm-field__error" role="alert">{errors.file}</p>}
                {selling && (
                  <p className="fm-create__note">
                    <Icon name="info" size={18} />
                    <span>Upload the full-quality song. We make the public preview and the MP3 buyers get from it, so what people hear is what they buy.</span>
                  </p>
                )}
                {currentUser && !isPlus && !selling && (
                  <p className="fm-create__upsell">
                    <PlusBadge size={16} />
                    <span>Want WAV uploads and files up to 90 MB? <a href="/subscription">Get Plus</a></span>
                  </p>
                )}
              </section>

              {/* Details */}
              <section className="fm-card fm-create__section" aria-labelledby="fm-create-details">
                <h2 id="fm-create-details" className="fm-create__section-title"><span>2</span>Details</h2>

                <div className="fm-field">
                  <label className="fm-field__label" htmlFor="fm-create-title">Title</label>
                  <input
                    ref={titleRef}
                    id="fm-create-title"
                    className={`fm-input${errors.title ? " has-error" : ""}`}
                    value={title}
                    onChange={(e) => { setTitle(e.target.value); clearError("title"); }}
                    maxLength={TITLE_MAX}
                    placeholder="Song name, or instrument and BPM"
                    aria-invalid={Boolean(errors.title)}
                    aria-describedby="fm-create-title-hint"
                  />
                  <span id="fm-create-title-hint" className="fm-create__field-foot">
                    {errors.title ? <span className="fm-field__error">{errors.title}</span> : <span />}
                    <span className="fm-field__hint">{title.length}/{TITLE_MAX}</span>
                  </span>
                </div>

                <div className="fm-field">
                  <label className="fm-field__label" htmlFor="fm-create-description">Description <span className="fm-create__optional">Optional</span></label>
                  <textarea
                    id="fm-create-description"
                    className="fm-input"
                    rows={4}
                    value={description}
                    onChange={(e) => setDescription(e.target.value)}
                    maxLength={DESCRIPTION_MAX}
                    placeholder="What's the vibe? What are you looking for from a feature?"
                  />
                  <span className="fm-create__field-foot">
                    <span />
                    <span className="fm-field__hint">{description.length}/{DESCRIPTION_MAX}</span>
                  </span>
                </div>

                <fieldset className="fm-create__tags" ref={tagsRef} aria-describedby={errors.tags ? "fm-create-tags-error" : undefined}>
                  <legend className="fm-field__label">What is it?</legend>
                  <div className="fm-create__chips">
                    {POST_TYPES.map((tag) => (
                      <button key={tag} type="button" className="fm-chip" aria-pressed={tags.includes(tag)} onClick={() => toggleTag(tag)}>
                        {tags.includes(tag) && <Icon name="check" size={14} strokeWidth={2.4} />}
                        {tag}
                      </button>
                    ))}
                  </div>
                </fieldset>

                <fieldset className="fm-create__tags">
                  <legend className="fm-field__label">Genres</legend>
                  <div className="fm-create__chips">
                    {MUSIC_GENRES.map((tag) => (
                      <button key={tag} type="button" className="fm-chip" aria-pressed={tags.includes(tag)} onClick={() => toggleTag(tag)}>
                        {tags.includes(tag) && <Icon name="check" size={14} strokeWidth={2.4} />}
                        {tag}
                      </button>
                    ))}
                  </div>
                </fieldset>
                {errors.tags
                  ? <p id="fm-create-tags-error" className="fm-field__error" role="alert">{errors.tags}</p>
                  : <p className="fm-field__hint">Pick at least one. Tags decide where your post shows up in the feed filters.</p>}
              </section>

              {/* Features */}
              <section className="fm-card fm-create__section" aria-labelledby="fm-create-features">
                <h2 id="fm-create-features" className="fm-create__section-title"><span>3</span>Features <span className="fm-create__optional">Optional</span></h2>
                <p className="fm-create__note">
                  <Icon name="info" size={18} />
                  <span>Everyone you add gets a request. The post goes live once they&apos;ve all accepted.</span>
                </p>
                <UserPicker
                  label="Who's on this track?"
                  exclude={currentUser ? [currentUser.userName] : []}
                  selected={features.map((u) => u.userName)}
                  onPick={toggleFeature}
                />
                {features.length > 0 && (
                  <ul className="fm-person-chips" aria-label="Featured artists">
                    {features.map((user) => (
                      <li key={user.userName} className="fm-person-chip">
                        <img src={user.profilePic || DEFAULT_AVATAR} alt="" />
                        {user.userName}
                        <button type="button" onClick={() => toggleFeature(user)} aria-label={`Remove ${user.userName}`}>
                          <Icon name="close" size={14} />
                        </button>
                      </li>
                    ))}
                  </ul>
                )}
              </section>

              {/* Downloads and selling */}
              <section className="fm-card fm-create__section" aria-labelledby="fm-create-downloads" ref={saleRef}>
                <h2 id="fm-create-downloads" className="fm-create__section-title"><span>4</span>Downloads</h2>
                <div className="fm-create__options" role="radiogroup" aria-label="Who can download this track">
                  {[
                    { value: "none", title: "Stream only", text: "People can play it, but not download it." },
                    { value: "free", title: "Free download", text: "Anyone can download this track from the player." },
                    { value: "sell", title: "Sell licences", text: "Artists buy a licence to use it. You set the prices." },
                  ].map((option) => (
                    <label key={option.value} className={`fm-create__option${downloadMode === option.value ? " is-selected" : ""}`}>
                      <input
                        type="radio"
                        name="fm-create-download"
                        value={option.value}
                        checked={downloadMode === option.value}
                        onChange={() => { setDownloadMode(option.value); clearError("sale"); }}
                      />
                      <span className="fm-create__switch-text">
                        <span className="fm-create__switch-title">{option.title}</span>
                        <span className="fm-create__muted">{option.text}</span>
                      </span>
                    </label>
                  ))}
                </div>

                {selling && !seller?.ready && (
                  <div className="fm-create__note fm-create__sale-setup">
                    <Icon name="wallet" size={18} />
                    <span>
                      {seller?.connected
                        ? "Finish setting up payouts with Stripe to start selling. "
                        : "To sell, connect a payout account first. Stripe handles payments, payouts and tax forms. "}
                      <a href="/selling" target="_blank" rel="noopener">{seller?.connected ? "Finish setup" : "Set up payouts"}</a>
                      {" "}(opens in a new tab, so you don&apos;t lose this post), then{" "}
                      <button type="button" className="fm-link-btn" onClick={() => getSellerStatus().then(setSeller).catch(() => {})}>check again</button>.
                    </span>
                  </div>
                )}

                {selling && seller?.ready && !seller.termsAccepted && (
                  <SellerTerms onAccepted={() => { setSeller((s) => ({ ...s, termsAccepted: true })); clearError("sale"); }} />
                )}

                {selling && seller?.ready && (
                  <div className="fm-create__sale">
                    <fieldset className="fm-create__tiers">
                      <legend className="fm-field__label">Licences</legend>
                      {tierRows.map((t) => (
                        <div key={t.id} className={`fm-create__tier${t.active ? " is-on" : ""}${t.blocked ? " is-blocked" : ""}`}>
                          <label className="fm-create__tier-check">
                            <input
                              type="checkbox"
                              checked={t.active}
                              disabled={Boolean(t.blocked)}
                              onChange={(e) => setTier(t.id, { on: e.target.checked })}
                            />
                            <span className="fm-create__switch-text">
                              <span className="fm-create__switch-title">{t.name}</span>
                              <span className="fm-create__muted">{t.blocked || `${t.files} · ${t.detail}`}</span>
                            </span>
                          </label>
                          {t.active && (
                            <div className="fm-create__tier-price">
                              <div className="fm-create__price">
                                <span aria-hidden="true">$</span>
                                <input
                                  className={`fm-input${!t.valid ? " has-error" : ""}`}
                                  type="number"
                                  inputMode="decimal"
                                  min={minPrice}
                                  max={maxPrice}
                                  step="0.01"
                                  aria-label={`${t.name} price (USD)`}
                                  value={t.price}
                                  onChange={(e) => setTier(t.id, { price: e.target.value })}
                                />
                              </div>
                              <span className="fm-field__hint">
                                {t.valid ? `You get ${formatCents(t.share)}` : `${formatCents(minPrice * 100)}–${formatCents(maxPrice * 100)}`}
                              </span>
                            </div>
                          )}
                        </div>
                      ))}
                      <p className="fm-field__hint">
                        You get {100 - feePercent}% of each price. Buyers also pay a small service fee on top, and get a licence PDF with the terms.
                      </p>
                    </fieldset>

                    {features.length > 0 && (
                      <fieldset className="fm-create__tiers fm-create__splits">
                        <legend className="fm-field__label">Share sales with featured artists</legend>
                        {features.map((user) => {
                          const percent = splitOf(user.userName);
                          return (
                            <div key={user.userName} className="fm-create__split">
                              <label htmlFor={`fm-split-${user.userName}`}>{user.userName}</label>
                              <output htmlFor={`fm-split-${user.userName}`}>{percent}%</output>
                              <input
                                id={`fm-split-${user.userName}`}
                                type="range"
                                min="0"
                                max="100"
                                value={percent}
                                onChange={(e) => setSplits((prev) => ({ ...prev, [user.userName]: Math.min(Number(e.target.value), 100 - (splitTotal - percent)) }))}
                              />
                              {percent > 0 && (
                                <span className="fm-field__hint">
                                  Gets {splitTiers.map((t) => `${formatCents(splitCents(t.share, percent))} per ${t.name}`).join(" · ")}
                                </span>
                              )}
                            </div>
                          );
                        })}
                        <p className="fm-field__hint">
                          {splitTotal > 0
                            ? `You keep ${100 - splitTotal}%: ${splitTiers.map((t) => `${formatCents(ownCents(t.share))} per ${t.name}`).join(" · ")}. `
                            : "Right now you keep it all. "}
                          Percentages are of your share, after FeatureMe&apos;s {feePercent}%. They see theirs before accepting, and it can&apos;t be changed later.
                          {splitTotal > 0 && " Nobody can buy this until they've set up payouts."}
                        </p>
                      </fieldset>
                    )}

                    <div className="fm-field">
                      <span className="fm-field__label">
                        Stems {!stemsNeeded && <span className="fm-create__optional">Optional</span>}
                      </span>
                      <input
                        ref={stemsInputRef}
                        type="file"
                        accept=".zip,application/zip"
                        hidden
                        onChange={(e) => { chooseStems(e.target.files?.[0]); e.target.value = ""; }}
                      />
                      {stems ? (
                        <div className="fm-create__file">
                          <span className="fm-create__file-icon"><Icon name="file" /></span>
                          <span className="fm-create__file-meta">
                            <span className="fm-create__file-name">{stems.name}</span>
                            <span className="fm-create__muted">{formatSize(stems.size)}</span>
                          </span>
                          <button type="button" className="fm-btn fm-btn--secondary" onClick={() => stemsInputRef.current?.click()} disabled={submitting}>Replace</button>
                          <button type="button" className="fm-icon-btn" onClick={() => setStems(null)} disabled={submitting} aria-label="Remove stems">
                            <Icon name="close" />
                          </button>
                        </div>
                      ) : (
                        <button type="button" className="fm-btn fm-btn--secondary fm-create__sale-pick" onClick={() => stemsInputRef.current?.click()}>
                          <Icon name="file" size={18} />
                          Choose a ZIP (up to {STEMS_FILE.maxMB} MB)
                        </button>
                      )}
                      <span className="fm-field__hint">The separate tracks (drums, melody, bass…) in one ZIP. Included in the Stems lease and exclusive rights.</span>
                    </div>

                    <fieldset className="fm-field fm-create__tiers">
                      <legend className="fm-field__label">Public preview</legend>
                      <div className="fm-create__options fm-create__options--two" role="radiogroup" aria-label="Public preview">
                        {[
                          { value: "FULL", title: "Full song", text: "Lower quality (128 kbps)" },
                          { value: "CLIP", title: "First 60 seconds", text: "Fades out at one minute" },
                        ].map((option) => (
                          <label key={option.value} className={`fm-create__option${preview === option.value ? " is-selected" : ""}`}>
                            <input
                              type="radio"
                              name="fm-create-preview"
                              value={option.value}
                              checked={preview === option.value}
                              onChange={() => setPreview(option.value)}
                            />
                            <span className="fm-create__switch-text">
                              <span className="fm-create__switch-title">{option.title}</span>
                              <span className="fm-create__muted">{option.text}</span>
                            </span>
                          </label>
                        ))}
                      </div>
                    </fieldset>
                  </div>
                )}
                {errors.sale && <p className="fm-field__error" role="alert">{errors.sale}</p>}
              </section>
            </div>

            {/* Preview + publish */}
            <aside className="fm-create__rail" aria-label="Preview and publish">
              <div className="fm-create__sticky">
                <p className="fm-create__rail-label">Preview</p>
                <article className="fm-card fm-create__preview" aria-label="How your post will look">
                  <div className="fm-create__preview-cover" style={bannerStyle(currentUser || {})}>
                    {freeDownload && <span className="fm-pill fm-pill--accent">Free download</span>}
                    {selling && Number.isFinite(lowestCents) && <span className="fm-pill fm-pill--accent">From {formatCents(lowestCents)}</span>}
                  </div>
                  <div className="fm-create__preview-body">
                    <div className="fm-create__preview-by">
                      <img src={currentUser?.profilePic || DEFAULT_AVATAR} alt="" />
                      <span>{currentUser?.userName || "You"}</span>
                      {isPlus && <PlusBadge size={16} />}
                      <span className="fm-create__muted">· Just now</span>
                    </div>
                    <h3 className={`fm-create__preview-title${title.trim() ? "" : " is-placeholder"}`}>{title.trim() || "Your track title"}</h3>
                    {features.length > 0 && (
                      <p className="fm-create__preview-feat">feat. {features.map((u) => u.userName).join(", ")}</p>
                    )}
                    {description.trim() && <p className="fm-create__preview-desc">{description.trim()}</p>}
                    {tags.length > 0 && (
                      <div className="fm-create__preview-tags">
                        {[...typeTags, ...genreTags].map((tag) => <span key={tag} className="fm-tag">{tag}</span>)}
                      </div>
                    )}
                  </div>
                </article>

                <div className="fm-create__publish">
                  {missing.length > 0 && !submitting && (
                    <ul className="fm-create__todo" aria-label="Still needed">
                      {missing.map((item) => <li key={item}>{item}</li>)}
                    </ul>
                  )}
                  {features.length > 0 && missing.length === 0 && !submitting && (
                    <p className="fm-create__muted">
                      This goes live after {features.length === 1 ? features[0].userName : `all ${features.length} featured artists`} accept{features.length === 1 ? "s" : ""}.
                    </p>
                  )}
                  {submitError && <p className="fm-field__error" role="alert">{submitError}</p>}
                  <button type="submit" className="fm-btn fm-btn--primary fm-create__submit" disabled={submitting}>
                    {submitting
                      ? (progress < 100 ? `Uploading… ${progress}%` : "Finishing up…")
                      : (features.length > 0 ? "Post and send requests" : "Publish")}
                  </button>
                  {submitting && (
                    <div className="fm-create__progress" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={progress} aria-label="Upload progress">
                      <span style={{ width: `${progress}%` }} />
                    </div>
                  )}
                </div>
              </div>
            </aside>
          </div>
        </form>
      </main>

      <Footer />
    </div>
  );
}

export default CreatePost;
