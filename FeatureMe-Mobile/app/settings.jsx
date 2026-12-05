import React, { useCallback, useEffect, useState } from 'react';
import { Alert, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import Constants from 'expo-constants';
import { Screen } from '../components/Chrome';
import { Avatar, Button, Card, Field, Icon, Notice, ScreenHeader } from '../components/ui/kit';
import { colors, space, type } from '../theme';
import { errorMessage } from '../services/api';
import { changePassword, deleteAccount } from '../services/content';
import { logOut, useBlocked, useSession } from '../services/session';
import { getSignInMethods, linkProvider, unlinkProvider, useSocialSignIn } from '../services/socialSignIn';
import { openPrivacy, openTerms, openWebsite } from '../utils/links';

function Row({ icon, label, detail, onPress, danger, last }) {
  return (
    <Pressable onPress={onPress} accessibilityRole="button" style={({ pressed }) => [styles.row, !last && styles.divider, pressed && { backgroundColor: colors.surface2 }]}>
      <Icon name={icon} size={18} color={danger ? colors.danger : colors.text2} />
      <Text style={[type.body, { flex: 1, color: danger ? colors.danger : colors.text }]}>{label}</Text>
      {detail ? <Text style={type.small}>{detail}</Text> : null}
      {danger ? null : <Icon name="chevron-right" size={18} color={colors.muted} />}
    </Pressable>
  );
}

const Section = ({ title, children }) => (
  <View style={{ gap: 8 }}>
    <Text style={[type.label, { paddingHorizontal: 4 }]}>{title}</Text>
    <Card padded={false}>{children}</Card>
  </View>
);

export default function Settings() {
  const { user: me } = useSession();
  const blocked = useBlocked();
  const [showPassword, setShowPassword] = useState(false);
  // { apple, google, password }: which ways this account can sign in (null while loading)
  const [methods, setMethods] = useState(null);
  const available = useSocialSignIn();

  const loadMethods = useCallback(() => getSignInMethods().then(setMethods).catch(() => {}), []);
  useEffect(() => { loadMethods(); }, [loadMethods]);
  const hasPassword = methods?.password !== false;

  const toggle = (provider) => () => {
    if (!methods) return;
    const name = provider === 'apple' ? 'Apple' : 'Google';
    if (!methods[provider]) {
      linkProvider(provider)
        .then((next) => { if (next) { setMethods(next); Alert.alert(`Sign in with ${name} is on`, `You can now log in with ${name} as well.`); } })
        .catch((err) => Alert.alert(`Couldn't turn on Sign in with ${name}`, errorMessage(err)));
      return;
    }
    const other = provider === 'apple' ? methods.google : methods.apple;
    if (!methods.password && !other) {
      Alert.alert('Set a password first', `${name} is your only way to log in right now. Set a password below, then you can stop using ${name}.`);
      return;
    }
    Alert.alert(`Stop signing in with ${name}?`, 'You can still log in the other ways you have set up.', [
      { text: 'Cancel', style: 'cancel' },
      {
        text: `Stop using ${name}`,
        style: 'destructive',
        onPress: () => unlinkProvider(provider).then(setMethods).catch((err) => Alert.alert("Couldn't change that", errorMessage(err))),
      },
    ]);
  };

  const confirmLogOut = () => Alert.alert('Log out?', undefined, [
    { text: 'Cancel', style: 'cancel' },
    { text: 'Log out', style: 'destructive', onPress: () => logOut() },
  ]);

  const confirmDelete = () => Alert.alert(
    'Delete your account?',
    'Your profile, posts, comments and messages are removed for good. This can\'t be undone. If you pay for Plus through Apple, cancel it in your Apple subscriptions as well.',
    [
      { text: 'Cancel', style: 'cancel' },
      {
        text: 'Delete account',
        style: 'destructive',
        onPress: async () => {
          try {
            await deleteAccount(me.id);
            await logOut();
          } catch (err) {
            Alert.alert("Couldn't delete your account", errorMessage(err));
          }
        },
      },
    ],
  );

  if (!me) return null;

  return (
    <Screen>
      <ScreenHeader title="Settings" />
      <ScrollView contentContainerStyle={styles.content}>
        <Pressable onPress={() => router.push('/me')} style={styles.me} accessibilityRole="button">
          <Avatar uri={me.profilePic} name={me.userName} size={48} />
          <View style={{ flex: 1 }}>
            <Text style={type.heading}>{me.userName}</Text>
            <Text style={type.small}>{me.role === 'USERPLUS' ? 'FeatureMe Plus' : 'Free plan'}</Text>
          </View>
        </Pressable>

        <Section title="Your stuff">
          <Row icon="heart" label="Liked tracks" onPress={() => router.push('/liked')} />
          <Row icon="edit-2" label="Edit profile" onPress={() => router.push('/edit-profile')} />
          <Row icon="zap" label="FeatureMe Plus" detail={me.role === 'USERPLUS' ? 'Active' : null} onPress={() => router.push('/subscription')} last />
        </Section>

        <Section title="Notifications">
          <Row icon="bell" label="Push notifications" onPress={() => router.push('/notification-settings')} last />
        </Section>

        <Section title="Privacy and safety">
          <Row icon="slash" label="Blocked accounts" detail={blocked.size ? String(blocked.size) : null} onPress={() => router.push('/blocked')} last />
        </Section>

        <Section title="Account">
          {methods && (available.apple || methods.apple) ? (
            <Row icon="key" label="Sign in with Apple" detail={methods.apple ? 'On' : 'Off'} onPress={toggle('apple')} />
          ) : null}
          {methods && (available.google || methods.google) ? (
            <Row icon="key" label="Sign in with Google" detail={methods.google ? 'On' : 'Off'} onPress={toggle('google')} />
          ) : null}
          <Row icon="lock" label={hasPassword ? 'Change password' : 'Set a password'} onPress={() => setShowPassword((s) => !s)} last={!showPassword} />
          {showPassword ? <PasswordForm hasPassword={hasPassword} onDone={() => { setShowPassword(false); loadMethods(); }} /> : null}
        </Section>

        <Section title="About">
          <Row icon="globe" label="Open featureme.co" onPress={() => openWebsite('/')} />
          <Row icon="file-text" label="Terms of Service" onPress={openTerms} />
          <Row icon="shield" label="Privacy Policy" onPress={openPrivacy} />
          <Row icon="alert-triangle" label="Report a bug" onPress={() => router.push('/report-bug')} last />
        </Section>

        <Card padded={false}>
          <Row icon="log-out" label="Log out" onPress={confirmLogOut} danger />
          <Row icon="trash-2" label="Delete account" onPress={confirmDelete} danger last />
        </Card>

        <Text style={[type.tiny, { textAlign: 'center' }]}>FeatureMe {Constants.expoConfig?.version || ''}</Text>
      </ScrollView>
    </Screen>
  );
}

function PasswordForm({ hasPassword, onDone }) {
  const [current, setCurrent] = useState('');
  const [next, setNext] = useState('');
  const [confirm, setConfirm] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const save = async () => {
    if (next.length < 6) return setError('Use at least 6 characters.');
    if (next !== confirm) return setError("The new passwords don't match.");
    setBusy(true);
    setError(null);
    try {
      await changePassword(hasPassword ? current : undefined, next);
      Alert.alert(hasPassword ? 'Password changed' : 'Password set', hasPassword ? undefined : 'You can now log in with your email or username and this password too.');
      onDone();
    } catch (err) {
      setError(errorMessage(err, "Couldn't change your password. Check your current password."));
    } finally {
      setBusy(false);
    }
    return undefined;
  };

  return (
    <View style={[styles.inner, { gap: 12 }]}>
      {hasPassword ? <Field label="Current password" value={current} onChangeText={setCurrent} secureTextEntry autoComplete="current-password" textContentType="password" /> : null}
      <Field label="New password" value={next} onChangeText={setNext} secureTextEntry autoComplete="new-password" textContentType="newPassword" />
      <Field label="Confirm new password" value={confirm} onChangeText={setConfirm} secureTextEntry autoComplete="new-password" textContentType="newPassword" />
      {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
      <Button title="Save password" onPress={save} loading={busy} />
    </View>
  );
}

const styles = StyleSheet.create({
  content: { padding: space[4], gap: space[5], paddingBottom: space[10] },
  me: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 50, paddingHorizontal: 14 },
  divider: { borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
  inner: { padding: 14, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
});
