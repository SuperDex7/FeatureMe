// Create an account: email and password, email code, username, optional profile (same steps as the website).
// Or Sign in with Apple / Google at the top, which skips to picking a username (app/choose-username.jsx).
import React, { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import * as ImagePicker from 'expo-image-picker';
import { Image } from 'expo-image';
import AuthLayout, { PasswordToggle } from '../components/AuthLayout';
import { Avatar, Button, Field, Icon, Notice } from '../components/ui/kit';
import { colors, type, fonts } from '../theme';
import api, { errorMessage } from '../services/api';
import { logIn } from '../services/session';
import SocialSignInButtons from '../components/SocialSignInButtons';
import { useLaunch } from '../services/launch';

const PASSWORD_MIN = 6;
const RESEND_SECONDS = 30;
// The website only asks for 3+ characters; spaces and slashes would break profile links
const USERNAME_RULE = /^[^\s/\\?#]{3,30}$/;

export default function Signup() {
  // Before launch, signing up reserves the name; they're emailed when FeatureMe opens
  const beforeLaunch = useLaunch().status === 'closed';
  const [step, setStep] = useState(1);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [show, setShow] = useState(false);
  const [code, setCode] = useState('');
  const [token, setToken] = useState('');
  const [userName, setUserName] = useState('');
  const [nameCheck, setNameCheck] = useState({ name: '', available: null });
  const [bio, setBio] = useState('');
  const [location, setLocation] = useState('');
  const [photo, setPhoto] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const [resendIn, setResendIn] = useState(0);

  useEffect(() => {
    if (resendIn <= 0) return undefined;
    const t = setTimeout(() => setResendIn((s) => s - 1), 1000);
    return () => clearTimeout(t);
  }, [resendIn]);

  // Check the username as they type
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
  let nameState = null; // null | checking | ok | taken | invalid
  if (name && !nameValid) nameState = 'invalid';
  else if (name && nameCheck.name !== name) nameState = 'checking';
  else if (name && nameCheck.available !== null) nameState = nameCheck.available ? 'ok' : 'taken';

  const run = async (fn, fallback) => {
    setBusy(true);
    setError(null);
    try {
      await fn();
    } catch (err) {
      setError(errorMessage(err, fallback));
    } finally {
      setBusy(false);
    }
  };

  const step1 = () => {
    if (!/^\S+@\S+\.\S+$/.test(email.trim())) return setError('Enter a valid email address.');
    if (password.length < PASSWORD_MIN) return setError(`Your password needs at least ${PASSWORD_MIN} characters.`);
    if (password !== confirm) return setError("The passwords don't match.");
    return run(async () => {
      const { data } = await api.get(`/user/auth/check-email/${encodeURIComponent(email.trim())}`);
      if (data && data.available === false) {
        throw Object.assign(new Error('taken'), { response: { data: { error: 'An account with this email already exists. Log in instead.' } } });
      }
      await api.post('/user/auth/email-verification/send', { email: email.trim() });
      setResendIn(RESEND_SECONDS);
      setInfo(null);
      setStep(2);
    }, "Couldn't send the verification code. Try again.");
  };

  const resend = () => run(async () => {
    await api.post('/user/auth/email-verification/send', { email: email.trim() });
    setResendIn(RESEND_SECONDS);
    setInfo('New code sent.');
  }, "Couldn't resend the code.");

  const step2 = () => {
    if (!code.trim()) return setError('Enter the code from the email.');
    return run(async () => {
      const { data } = await api.post('/user/auth/email-verification/verify', { email: email.trim(), code: code.trim() });
      setToken(data.verificationToken);
      setInfo(null);
      setStep(3);
    }, 'That code is wrong or has expired.');
  };

  const step3 = () => {
    if (nameState === 'invalid') return setError('Use 3 to 30 characters, without spaces or slashes.');
    if (nameState === 'taken') return setError('That username is taken.');
    if (nameState !== 'ok') return setError('Pick a username.');
    setError(null);
    return setStep(4);
  };

  const pickPhoto = async () => {
    const result = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'], allowsEditing: true, aspect: [1, 1], quality: 0.85 });
    if (!result.canceled && result.assets?.[0]) setPhoto(result.assets[0]);
  };

  const create = () => run(async () => {
    const user = {
      userName: userName.trim(),
      password,
      email: email.trim(),
      role: 'USER',
      bio: bio.trim(),
      about: '',
      profilePic: '/dpp.jpg',
      banner: '/pb.jpg',
      location: location.trim(),
      socialMedia: [],
      badges: [],
      demo: [],
      featuredOn: [],
      posts: [],
    };
    const form = new FormData();
    form.append('user', JSON.stringify(user));
    form.append('verificationToken', token);
    if (photo) form.append('pp', { uri: photo.uri, name: photo.fileName || `profile-${Date.now()}.jpg`, type: photo.mimeType || 'image/jpeg' });
    try {
      const { data: made } = await api.post('/user/auth/create', form, { timeout: 60000 });
      if (made?.reserved) {
        router.replace({ pathname: '/reserved', params: { name: made.userName } });
        return;
      }
    } catch (err) {
      if (err.response?.status === 403) {
        setToken('');
        setCode('');
        setResendIn(0);
        setStep(2);
        throw Object.assign(err, { response: { data: { error: 'Your email check expired. Ask for a new code to finish signing up.' } } });
      }
      if (err.response?.status === 409) {
        throw Object.assign(err, { response: { data: { error: 'That email or username was just taken. Go back and pick another.' } } });
      }
      throw err;
    }
    const result = await logIn(email.trim(), password);
    if (!result.ok) router.replace('/login');
    // On success the layout opens the app
  }, "Couldn't create your account. Try again.");

  const footer = (
    <Text style={[type.small, { textAlign: 'center', marginTop: 16 }]}>
      Already have an account?{' '}
      <Text style={{ color: colors.accentText, fontWeight: '600', fontFamily: fonts.w600 }} onPress={() => router.replace('/login')} accessibilityRole="link">Log in</Text>
    </Text>
  );
  const messages = (
    <>
      {info ? <Notice icon="check">{info}</Notice> : null}
      {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
    </>
  );
  const back = (to) => () => { setError(null); setInfo(null); setStep(to); };
  const progress = <Text style={[type.label, { textAlign: 'center' }]}>Step {step} of 4</Text>;

  if (step === 1) {
    return (
      <AuthLayout
        title={beforeLaunch ? 'Reserve your username' : 'Create your account'}
        subtitle={beforeLaunch
          ? "FeatureMe isn't open yet. Sign up now to claim your name, and we'll email you when it opens."
          : "Join the artists sharing and featuring on each other's music."}
        footer={footer}
      >
        <SocialSignInButtons signUp onError={setError} />
        {progress}
        <Field label="Email" value={email} onChangeText={setEmail} keyboardType="email-address" autoCapitalize="none" autoCorrect={false} autoComplete="email" textContentType="emailAddress" />
        <Field label="Password" value={password} onChangeText={setPassword} secureTextEntry={!show} autoComplete="new-password" textContentType="newPassword" hint={`At least ${PASSWORD_MIN} characters`} right={<PasswordToggle shown={show} onToggle={() => setShow((s) => !s)} />} />
        <Field label="Confirm password" value={confirm} onChangeText={setConfirm} secureTextEntry={!show} autoComplete="new-password" textContentType="newPassword" returnKeyType="next" onSubmitEditing={step1} />
        {messages}
        <Button title="Continue" size="lg" onPress={step1} loading={busy} />
      </AuthLayout>
    );
  }
  if (step === 2) {
    return (
      <AuthLayout title="Check your email" subtitle={`We sent a 6-digit code to ${email.trim()}.`} footer={footer} onBack={back(1)}>
        {progress}
        <Field label="Code" value={code} onChangeText={(v) => setCode(v.replace(/\D/g, '').slice(0, 6))} keyboardType="number-pad" autoComplete="one-time-code" textContentType="oneTimeCode" maxLength={6} onSubmitEditing={step2} inputStyle={{ letterSpacing: 6, fontSize: 22, fontFamily: fonts.w400 }} />
        {messages}
        <Button title="Continue" size="lg" onPress={step2} loading={busy} />
        <Button title={resendIn > 0 ? `Resend code in ${resendIn}s` : 'Resend code'} variant="ghost" onPress={resend} disabled={resendIn > 0 || busy} />
      </AuthLayout>
    );
  }
  if (step === 3) {
    const hint = { checking: 'Checking…', ok: 'Available', taken: 'Taken', invalid: '3 to 30 characters, no spaces or slashes' }[nameState];
    return (
      <AuthLayout title="Pick a username" subtitle="It's how other artists will find and tag you." footer={footer} onBack={back(2)}>
        {progress}
        <Field
          label="Username"
          value={userName}
          onChangeText={setUserName}
          autoCapitalize="none"
          autoCorrect={false}
          autoComplete="username-new"
          maxLength={30}
          error={nameState === 'taken' ? 'That username is taken.' : null}
          hint={hint}
          right={nameState === 'ok' ? <Icon name="check-circle" size={18} color={colors.accent} /> : null}
          onSubmitEditing={step3}
        />
        {messages}
        <Button title="Continue" size="lg" onPress={step3} disabled={nameState === 'checking'} />
      </AuthLayout>
    );
  }
  return (
    <AuthLayout title="Set up your profile" subtitle="All optional. You can change these any time." footer={footer} onBack={back(3)}>
      {progress}
      <Pressable onPress={pickPhoto} style={styles.photo} accessibilityRole="button" accessibilityLabel={photo ? 'Change profile picture' : 'Add a profile picture'}>
        {photo ? <Image source={{ uri: photo.uri }} style={styles.photoImg} contentFit="cover" /> : <Avatar name={userName} size={88} />}
        <View style={styles.photoBadge}><Icon name="camera" size={14} color={colors.accentInk} /></View>
      </Pressable>
      <Field label="Bio" value={bio} onChangeText={setBio} maxLength={50} placeholder="Singer, producer, guitarist…" />
      <Field label="Location" value={location} onChangeText={setLocation} maxLength={50} placeholder="City, country" />
      {messages}
      <Button title={beforeLaunch ? 'Reserve my username' : 'Create account'} size="lg" onPress={create} loading={busy} />
    </AuthLayout>
  );
}

const styles = StyleSheet.create({
  photo: { alignSelf: 'center', width: 88, height: 88 },
  photoImg: { width: 88, height: 88, borderRadius: 44 },
  photoBadge: { position: 'absolute', right: 0, bottom: 0, width: 28, height: 28, borderRadius: 14, backgroundColor: colors.accent, alignItems: 'center', justifyContent: 'center', borderWidth: 2, borderColor: colors.bg },
});
