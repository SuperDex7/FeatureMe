// Why a buyer reported a purchase (the server accepts these values only)
export const REPORT_REASONS = [
  { value: "WRONG_FILE", label: "Wrong, empty or broken file" },
  { value: "BAD_QUALITY", label: "Not the quality advertised" },
  { value: "NOT_THEIR_BEAT", label: "I don't think it's their beat" },
  { value: "OTHER", label: "Something else" },
];

// Reporting posts, comments, profiles and messages (the server accepts these values only)
export const CONTENT_REPORT_REASONS = {
  POST: [
    { value: "SPAM", label: "Spam or a scam" },
    { value: "STOLEN_MUSIC", label: "Stolen music, or not theirs to share" },
    { value: "SEXUAL", label: "Sexual content" },
    { value: "HATE", label: "Hate or harassment" },
    { value: "VIOLENCE", label: "Violence or something dangerous" },
    { value: "OTHER", label: "Something else" },
  ],
  COMMENT: [
    { value: "SPAM", label: "Spam or a scam" },
    { value: "HARASSMENT", label: "Harassment or bullying" },
    { value: "HATE", label: "Hate speech" },
    { value: "SEXUAL", label: "Sexual content" },
    { value: "OTHER", label: "Something else" },
  ],
  PROFILE: [
    { value: "IMPERSONATION", label: "Pretending to be someone else" },
    { value: "INAPPROPRIATE_IMAGE", label: "Inappropriate picture or banner" },
    { value: "SPAM", label: "Spam or a scam" },
    { value: "HATE", label: "Hate or harassment" },
    { value: "OTHER", label: "Something else" },
  ],
  MESSAGE: [
    { value: "SPAM", label: "Spam or a scam" },
    { value: "HARASSMENT", label: "Harassment or bullying" },
    { value: "SEXUAL", label: "Unwanted sexual content" },
    { value: "THREATS", label: "Threats" },
    { value: "OTHER", label: "Something else" },
  ],
};

export const CONTENT_TYPE_LABELS = { POST: "post", COMMENT: "comment", PROFILE: "profile", MESSAGE: "message" };
