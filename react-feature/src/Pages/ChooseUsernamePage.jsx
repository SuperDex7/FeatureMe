import { useEffect, useState } from "react";
import { Navigate, useLocation, useNavigate } from "react-router-dom";
import AuthLayout, { AuthAlert } from "../Components/AuthLayout";
import Icon from "../Components/ui/Icon";
import ValidationService from "../services/ValidationService";
import { finishSocialSignup } from "../services/socialSignIn";

// Same rule as the server: spaces and slashes would break profile links
const USERNAME_RULE = /^[^\s/\\?#]{3,30}$/;

// After Sign in with Apple or Google, someone new picks a username and the account is made
function ChooseUsernamePage() {
  const navigate = useNavigate();
  const { state } = useLocation();
  const ticket = state?.ticket;
  const after = state?.after || "/home";
  const [userName, setUserName] = useState(state?.suggested || "");
  const [check, setCheck] = useState({ isValidating: false, available: null, error: null });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => () => ValidationService.clearAllValidations(), []);
  // Check the suggested name straight away
  useEffect(() => {
    if (state?.suggested) {
      ValidationService.checkUsernameAvailability(state.suggested, (r) => setCheck({ isValidating: false, available: r.available, error: r.error }));
    }
  }, [state?.suggested]);

  if (!ticket) return <Navigate to="/signup" replace />;

  const change = (event) => {
    const value = event.target.value;
    setUserName(value);
    setError("");
    setCheck({ isValidating: true, available: null, error: null });
    ValidationService.checkUsernameAvailability(value, (r) => setCheck({ isValidating: false, available: value ? r.available : null, error: r.error }));
  };

  const valid = USERNAME_RULE.test(userName.trim());
  const ready = valid && check.available === true && !check.isValidating;

  const submit = async (event) => {
    event.preventDefault();
    if (!valid) return setError("Use 3 to 30 characters, without spaces or slashes.");
    if (!ready || busy) return undefined;
    setBusy(true);
    try {
      const { data } = await finishSocialSignup(ticket, userName);
      // Before launch the name is reserved: no login until FeatureMe opens
      if (data?.status === "reserved") return navigate("/reserved", { replace: true, state: { userName: data.username } });
      navigate(after, { replace: true });
    } catch (err) {
      setError(err.response?.status === 410
        ? "That took too long. Go back and sign in again."
        : err.response?.data?.error || "Couldn't create your account. Try again.");
      setBusy(false);
    }
    return undefined;
  };

  return (
    <AuthLayout
      title="Pick a username"
      subtitle="It's how other artists will find and tag you. You can add a photo and bio after."
      footer={<>Changed your mind? <a href="/login">Back to log in</a></>}
    >
      {error && <AuthAlert>{error}</AuthAlert>}
      <form className="fm-auth__form" onSubmit={submit}>
        <div className="fm-field">
          <label className="fm-field__label" htmlFor="fm-choose-username">Username</label>
          <input
            id="fm-choose-username"
            className={`fm-input${check.available === false ? " has-error" : ""}`}
            value={userName}
            onChange={change}
            maxLength={30}
            autoComplete="username"
            autoCapitalize="none"
            spellCheck={false}
            autoFocus
            required
          />
          <span className="fm-auth__field-foot">
            {check.isValidating ? <p className="fm-auth__check" aria-live="polite">Checking…</p>
              : check.available === true && valid ? <p className="fm-auth__check is-ok" aria-live="polite"><Icon name="check" size={14} strokeWidth={2.4} />Available</p>
                : check.available === false ? <p className="fm-auth__check is-bad" aria-live="polite">{check.error || "Already taken"}</p>
                  : userName && !valid ? <p className="fm-auth__check is-bad" aria-live="polite">3 to 30 characters, no spaces or slashes</p> : null}
            <span className="fm-field__hint">{userName.length}/30</span>
          </span>
        </div>
        <p className="fm-auth__note">
          <Icon name="info" size={18} />
          <span>You can&apos;t change your username later, so pick one you&apos;ll want to keep.</span>
        </p>
        <button type="submit" className="fm-btn fm-btn--primary fm-auth__submit" disabled={!ready || busy}>
          {busy ? "Creating your account…" : "Create account"}
        </button>
      </form>
    </AuthLayout>
  );
}

export default ChooseUsernamePage;
