// After Sign in with Apple or Google, someone new picks their username, and the account is made.
import React, { useEffect, useState } from 'react';
import { router, useLocalSearchParams } from 'expo-router';
import AuthLayout from '../components/AuthLayout';
import { Button, Field, Icon, Notice } from '../components/ui/kit';
import { colors } from '../theme';
import api, { errorMessage } from '../services/api';
import { finishSocialSignup } from '../services/socialSignIn';

// Same rule as the sign-up screen and the server
const USERNAME_RULE = /^[^\s/\\?#]{3,30}$/;

export default function ChooseUsername() {
  const { ticket, suggested } = useLocalSearchParams();
  const [userName, setUserName] = useState(typeof suggested === 'string' ? suggested : '');
  const [nameCheck, setNameCheck] = useState({ name: '', available: null });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const name = userName.trim();
  const nameValid = USERNAME_RULE.test(name);
  useEffect(() => {
    if (!nameValid) return undefined;
    const t = setTimeout(() => {
      api.get(`/user/auth/check-username/${encodeURIComponent(name)}`)
        .then(({ data }) => setNameCheck({ name, available: Boolean(data?.available) }))
        .catch(() => setNameCheck({ name, available: null }));
    }, 400);
    return () => clearTimeout(t);
  }, [name, nameValid]);
  let nameState = null;
  if (name && !nameValid) nameState = 'invalid';
  else if (name && nameCheck.name !== name) nameState = 'checking';
  else if (name && nameCheck.available !== null) nameState = nameCheck.available ? 'ok' : 'taken';

  const create = async () => {
    if (nameState === 'invalid') return setError('Use 3 to 30 characters, without spaces or slashes.');
    if (nameState === 'taken') return setError('That username is taken.');
    if (!nameValid) return setError('Pick a username.');
    setBusy(true);
    setError(null);
    try {
      const result = await finishSocialSignup(String(ticket || ''), name);
      // Before launch the name is reserved; no login until it opens
      if (result.reserved) return router.replace({ pathname: '/reserved', params: { name: result.reserved } });
      if (!result.ok) {
        setError(result.error);
        setBusy(false);
      }
      // Logged in: the layout opens the app
    } catch (err) {
      if (err.response?.status === 410) {
        setBusy(false);
        setError('That took too long. Go back and sign in again.');
        return;
      }
      setError(errorMessage(err, "Couldn't create your account. Try again."));
      setBusy(false);
    }
  };

  const hint = { checking: 'Checking…', ok: 'Available', taken: 'Taken', invalid: '3 to 30 characters, no spaces or slashes' }[nameState];
  return (
    <AuthLayout
      title="Pick a username"
      subtitle="It's how other artists will find and tag you. You can add a photo and bio after."
      onBack={() => (router.canGoBack() ? router.back() : router.replace('/signup'))}
    >
      <Field
        label="Username"
        value={userName}
        onChangeText={setUserName}
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="username-new"
        maxLength={30}
        autoFocus
        error={nameState === 'taken' ? 'That username is taken.' : null}
        hint={hint}
        right={nameState === 'ok' ? <Icon name="check-circle" size={18} color={colors.accent} /> : null}
        returnKeyType="go"
        onSubmitEditing={create}
      />
      {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
      <Button title="Create account" size="lg" onPress={create} loading={busy} disabled={nameState === 'checking'} />
    </AuthLayout>
  );
}
