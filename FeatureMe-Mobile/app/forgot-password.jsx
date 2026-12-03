// Reset a password with a code sent by email (same steps as the website)
import React, { useEffect, useState } from 'react';
import { Alert, Text } from 'react-native';
import { router } from 'expo-router';
import AuthLayout, { PasswordToggle } from '../components/AuthLayout';
import { Button, Field, Notice } from '../components/ui/kit';
import { colors, type, fonts } from '../theme';
import api, { errorMessage } from '../services/api';

const PASSWORD_MIN = 6;
const RESEND_SECONDS = 30;

export default function ForgotPassword() {
  const [step, setStep] = useState(1);
  const [email, setEmail] = useState('');
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [show, setShow] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [info, setInfo] = useState(null);
  const [resendIn, setResendIn] = useState(0);

  useEffect(() => {
    if (resendIn <= 0) return undefined;
    const t = setTimeout(() => setResendIn((s) => s - 1), 1000);
    return () => clearTimeout(t);
  }, [resendIn]);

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

  const sendCode = () => {
    if (!/^\S+@\S+\.\S+$/.test(email.trim())) {
      setError('Enter the email address on your account.');
      return;
    }
    run(async () => {
      await api.post('/user/auth/forgot-password', { email: email.trim() });
      setInfo(null);
      setResendIn(RESEND_SECONDS);
      setStep(2);
    }, "Couldn't send a reset code. Try again.");
  };

  const resend = () => run(async () => {
    await api.post('/user/auth/forgot-password', { email: email.trim() });
    setResendIn(RESEND_SECONDS);
    setInfo('New code sent. Earlier codes no longer work.');
  }, "Couldn't resend the code. Try again.");

  const verify = () => {
    if (!code.trim()) {
      setError('Enter the code from the email.');
      return;
    }
    run(async () => {
      await api.post('/user/auth/verify-reset-code', { email: email.trim(), code: code.trim() });
      setInfo(null);
      setStep(3);
    }, 'That code is wrong or has expired.');
  };

  const reset = () => {
    if (password.length < PASSWORD_MIN) {
      setError(`Use at least ${PASSWORD_MIN} characters.`);
      return;
    }
    if (password !== confirm) {
      setError("The passwords don't match.");
      return;
    }
    run(async () => {
      await api.post('/user/auth/reset-password', { email: email.trim(), code: code.trim(), newPassword: password });
      Alert.alert('Password updated', 'Log in with your new password.');
      router.replace('/login');
    }, "Couldn't reset your password. Try again.");
  };

  const footer = (
    <Text style={[type.small, { textAlign: 'center', marginTop: 16 }]}>
      Remembered it?{' '}
      <Text style={{ color: colors.accentText, fontWeight: '600', fontFamily: fonts.w600 }} onPress={() => router.replace('/login')} accessibilityRole="link">Log in</Text>
    </Text>
  );
  const messages = (
    <>
      {info ? <Notice icon="check">{info}</Notice> : null}
      {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
    </>
  );

  if (step === 1) {
    return (
      <AuthLayout title="Reset your password" subtitle="Enter your email and we'll send you a code." footer={footer}>
        <Field label="Email" value={email} onChangeText={setEmail} keyboardType="email-address" autoCapitalize="none" autoCorrect={false} autoComplete="email" textContentType="emailAddress" returnKeyType="send" onSubmitEditing={sendCode} />
        {messages}
        <Button title="Send code" size="lg" onPress={sendCode} loading={busy} />
      </AuthLayout>
    );
  }

  if (step === 2) {
    return (
      <AuthLayout title="Check your email" subtitle={`We sent a 6-digit code to ${email.trim()}.`} footer={footer} onBack={() => { setError(null); setStep(1); }}>
        <Field label="Code" value={code} onChangeText={(v) => setCode(v.replace(/\D/g, '').slice(0, 6))} keyboardType="number-pad" autoComplete="one-time-code" textContentType="oneTimeCode" maxLength={6} returnKeyType="done" onSubmitEditing={verify} inputStyle={{ letterSpacing: 6, fontSize: 22, fontFamily: fonts.w400 }} />
        {messages}
        <Button title="Continue" size="lg" onPress={verify} loading={busy} />
        <Button title={resendIn > 0 ? `Resend code in ${resendIn}s` : 'Resend code'} variant="ghost" onPress={resend} disabled={resendIn > 0 || busy} />
      </AuthLayout>
    );
  }

  return (
    <AuthLayout title="Choose a new password" subtitle={`At least ${PASSWORD_MIN} characters.`} footer={footer} onBack={() => { setError(null); setStep(2); }}>
      <Field label="New password" value={password} onChangeText={setPassword} secureTextEntry={!show} autoComplete="new-password" textContentType="newPassword" right={<PasswordToggle shown={show} onToggle={() => setShow((s) => !s)} />} />
      <Field label="Confirm new password" value={confirm} onChangeText={setConfirm} secureTextEntry={!show} autoComplete="new-password" textContentType="newPassword" returnKeyType="done" onSubmitEditing={reset} />
      {messages}
      <Button title="Update password" size="lg" onPress={reset} loading={busy} />
    </AuthLayout>
  );
}
