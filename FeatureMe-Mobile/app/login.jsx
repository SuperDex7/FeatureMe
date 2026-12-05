import React, { useRef, useState } from 'react';
import { Text } from 'react-native';
import { router } from 'expo-router';
import AuthLayout, { PasswordToggle } from '../components/AuthLayout';
import { Button, Field, Notice } from '../components/ui/kit';
import { colors, type, fonts } from '../theme';
import { logIn } from '../services/session';
import SocialSignInButtons from '../components/SocialSignInButtons';

export default function Login() {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [show, setShow] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const passwordRef = useRef(null);

  const submit = async () => {
    if (!username.trim() || !password) {
      setError('Enter your username or email and your password.');
      return;
    }
    setBusy(true);
    setError(null);
    const result = await logIn(username, password);
    if (!result.ok) {
      setError(result.error);
      setBusy(false);
    }
    // On success the layout switches to the app by itself
  };

  return (
    <AuthLayout
      title="Welcome back"
      subtitle="Log in to share music and feature on tracks."
      footer={(
        <Text style={[type.small, { textAlign: 'center', marginTop: 16 }]}>
          New to FeatureMe?{' '}
          <Text style={{ color: colors.accentText, fontWeight: '600', fontFamily: fonts.w600 }} onPress={() => router.replace('/signup')} accessibilityRole="link">Create an account</Text>
        </Text>
      )}
    >
      <SocialSignInButtons onError={setError} />
      <Field
        label="Username or email"
        value={username}
        onChangeText={setUsername}
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="username"
        textContentType="username"
        returnKeyType="next"
        onSubmitEditing={() => passwordRef.current?.focus()}
      />
      <Field
        ref={passwordRef}
        label="Password"
        value={password}
        onChangeText={setPassword}
        secureTextEntry={!show}
        autoComplete="current-password"
        textContentType="password"
        returnKeyType="go"
        onSubmitEditing={submit}
        right={<PasswordToggle shown={show} onToggle={() => setShow((s) => !s)} />}
      />
      <Button title="Forgot password?" variant="ghost" size="sm" onPress={() => router.push('/forgot-password')} style={{ alignSelf: 'flex-end', marginTop: -8 }} />
      {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
      <Button title="Log in" size="lg" onPress={submit} loading={busy} />
    </AuthLayout>
  );
}
