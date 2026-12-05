// Bottom sheets any screen can open: the "..." menu, the report form, and the block confirm.
// <SheetHost /> is mounted once in the root layout.
import React, { useState, useSyncExternalStore } from 'react';
import { Alert, KeyboardAvoidingView, Modal, Platform, Pressable, ScrollView, StyleSheet, Text, View, useWindowDimensions } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Avatar, Button, Field, Icon, Notice } from './ui/kit';
import { colors, radius, space, type, fonts } from '../theme';
import { REPORT_REASONS, sendReport } from '../services/content';
import { blockUser, unblockUser } from '../services/session';
import { errorMessage } from '../services/api';

let current = null; // { kind: 'actions' | 'report', ...props }
const listeners = new Set();
const set = (next) => {
  current = next;
  listeners.forEach((l) => l());
};
const close = () => set(null);

/** actions: [{ label, icon, avatar: { uri, name }, danger, onPress }] */
export function showActions({ title, actions }) {
  set({ kind: 'actions', title, actions });
}

/** type: POST | COMMENT | PROFILE | MESSAGE; subject: e.g. "@maya's profile" */
export function showReport({ type, targetId, subject }) {
  set({ kind: 'report', type, targetId, subject });
}

/** Confirms, blocks, then calls onDone(true) */
export function confirmBlock(userName, onDone) {
  Alert.alert(
    `Block @${userName}?`,
    "You'll stop following each other. They won't be able to follow you, message you, comment on or like your posts, or feature you, and you won't see their posts, comments or messages. They aren't told.",
    [
      { text: 'Cancel', style: 'cancel' },
      {
        text: 'Block',
        style: 'destructive',
        onPress: async () => {
          try {
            await blockUser(userName);
            onDone?.(true);
          } catch (err) {
            Alert.alert("Couldn't block", errorMessage(err));
          }
        },
      },
    ],
  );
}

export async function doUnblock(userName, onDone) {
  try {
    await unblockUser(userName);
    onDone?.(false);
  } catch (err) {
    Alert.alert("Couldn't unblock", errorMessage(err));
  }
}

export function SheetHost() {
  const sheet = useSyncExternalStore(
    (l) => { listeners.add(l); return () => listeners.delete(l); },
    () => current,
    () => current,
  );
  return (
    <Modal visible={Boolean(sheet)} transparent animationType="fade" onRequestClose={close} statusBarTranslucent>
      {sheet?.kind === 'actions' ? <ActionsSheet {...sheet} /> : null}
      {sheet?.kind === 'report' ? <ReportSheet key={`${sheet.type}-${sheet.targetId}`} {...sheet} /> : null}
    </Modal>
  );
}

function Backdrop({ children }) {
  return (
    <View style={styles.backdrop}>
      <Pressable style={StyleSheet.absoluteFill} onPress={close} accessibilityRole="button" accessibilityLabel="Close" />
      {children}
    </View>
  );
}

function ActionsSheet({ title, actions }) {
  const insets = useSafeAreaInsets();
  return (
    <Backdrop>
      <View style={{ paddingHorizontal: 10, paddingBottom: Math.max(insets.bottom, 10), gap: 10 }}>
        <View style={styles.group}>
          {title ? <Text style={[type.small, styles.groupTitle]} numberOfLines={1}>{title}</Text> : null}
          {actions.map((a, i) => (
            <Pressable
              key={a.label}
              accessibilityRole="button"
              onPress={() => {
                close();
                // Let the sheet close before an alert or navigation
                setTimeout(() => a.onPress?.(), Platform.OS === 'ios' ? 350 : 50);
              }}
              style={({ pressed }) => [styles.action, (i > 0 || title) && styles.actionBorder, pressed && { backgroundColor: colors.surface2 }]}
            >
              {a.avatar ? <Avatar uri={a.avatar.uri} name={a.avatar.name} size={28} />
                : a.icon ? <Icon name={a.icon} size={20} color={a.danger ? colors.danger : colors.text} /> : null}
              <Text style={[styles.actionText, a.danger && { color: colors.danger }]}>{a.label}</Text>
            </Pressable>
          ))}
        </View>
        <Pressable onPress={close} accessibilityRole="button" style={({ pressed }) => [styles.cancel, pressed && { opacity: 0.7 }]}>
          <Text style={[styles.actionText, { fontWeight: '600', fontFamily: fonts.w600 }]}>Cancel</Text>
        </Pressable>
      </View>
    </Backdrop>
  );
}

function ReportSheet({ type: kind, targetId, subject }) {
  const insets = useSafeAreaInsets();
  const { height } = useWindowDimensions();
  // Up to just under the status bar, so the whole form fits on most phones without scrolling
  const maxHeight = height - insets.top - 8;
  const reasons = REPORT_REASONS[kind] || [];
  const [reason, setReason] = useState(null);
  const [details, setDetails] = useState('');
  const [state, setState] = useState('form'); // form | sending | sent
  const [error, setError] = useState(null);

  const send = async () => {
    if (!reason) {
      setError('Pick a reason.');
      return;
    }
    setState('sending');
    try {
      await sendReport(kind, targetId, reason, details);
      setState('sent');
    } catch (err) {
      setError(errorMessage(err, "Couldn't send the report. Try again."));
      setState('form');
    }
  };

  return (
    <Backdrop>
      <KeyboardAvoidingView behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <View style={[styles.panel, { maxHeight, paddingBottom: Math.max(insets.bottom, space[4]) }]}>
          <View style={styles.handle} />
          {state === 'sent' ? (
            <View style={{ gap: 12, paddingVertical: space[4] }}>
              <View style={styles.doneIcon}><Icon name="check" size={24} color={colors.accentText} /></View>
              <Text style={[type.title, { textAlign: 'center' }]}>Thanks for telling us</Text>
              <Text style={[type.body, { textAlign: 'center' }]}>
                We'll look at it. If it breaks our rules we'll take it down. You can also block the account so you don't see it.
              </Text>
              <Button title="Done" onPress={close} size="lg" style={{ marginTop: 8 }} />
            </View>
          ) : (
            <>
            <ScrollView style={{ flexShrink: 1 }} keyboardShouldPersistTaps="handled" contentContainerStyle={{ gap: 12, paddingBottom: 4 }}>
              <Text style={type.title} accessibilityRole="header">Report {subject}</Text>
              <Text style={type.small}>What's wrong? Reports are private: they won't know it was you.</Text>
              <View style={styles.reasons} accessibilityRole="radiogroup">
                {reasons.map((r, i) => {
                  const on = reason === r.value;
                  return (
                    <Pressable
                      key={r.value}
                      onPress={() => { setReason(r.value); setError(null); }}
                      accessibilityRole="radio"
                      accessibilityState={{ checked: on }}
                      style={[styles.reason, i > 0 && styles.actionBorder]}
                    >
                      <View style={[styles.radio, on && styles.radioOn]}>{on ? <View style={styles.radioDot} /> : null}</View>
                      <Text style={[type.body, { color: colors.text, flex: 1 }]}>{r.label}</Text>
                    </Pressable>
                  );
                })}
              </View>
              <Field
                label="Anything else? (optional)"
                value={details}
                onChangeText={setDetails}
                multiline
                maxLength={1000}
                placeholder="Add details that help us understand"
              />
              {error ? <Notice tone="danger" icon="alert-circle">{error}</Notice> : null}
            </ScrollView>
            {/* Outside the scrolling part, so Send is always on screen (even with the keyboard up) */}
            <View style={{ flexDirection: 'row', gap: 10, paddingTop: 12 }}>
              <Button title="Cancel" variant="secondary" onPress={close} style={{ flex: 1 }} disabled={state === 'sending'} />
              <Button title="Send report" onPress={send} loading={state === 'sending'} style={{ flex: 1 }} />
            </View>
            </>
          )}
        </View>
      </KeyboardAvoidingView>
    </Backdrop>
  );
}

const styles = StyleSheet.create({
  backdrop: { flex: 1, backgroundColor: colors.overlay, justifyContent: 'flex-end' },
  group: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.borderStrong, overflow: 'hidden' },
  groupTitle: { textAlign: 'center', paddingVertical: 12, paddingHorizontal: 16 },
  action: { flexDirection: 'row', alignItems: 'center', gap: 14, minHeight: 54, paddingHorizontal: 18 },
  actionBorder: { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  actionText: { color: colors.text, fontSize: 16, fontWeight: '500', fontFamily: fonts.w500 },
  cancel: { minHeight: 54, borderRadius: radius.lg, backgroundColor: colors.surface2, borderWidth: 1, borderColor: colors.borderStrong, alignItems: 'center', justifyContent: 'center' },
  panel: {
    backgroundColor: colors.bar,
    borderTopLeftRadius: radius.xl,
    borderTopRightRadius: radius.xl,
    borderWidth: 1,
    borderColor: colors.border,
    paddingHorizontal: space[4],
    paddingTop: 8,
  },
  handle: { alignSelf: 'center', width: 40, height: 4, borderRadius: 2, backgroundColor: colors.surface3, marginBottom: 12 },
  reasons: { backgroundColor: colors.surface, borderRadius: radius.md, borderWidth: 1, borderColor: colors.border },
  reason: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 50, paddingHorizontal: 14 },
  radio: { width: 22, height: 22, borderRadius: 11, borderWidth: 2, borderColor: colors.muted, alignItems: 'center', justifyContent: 'center' },
  radioOn: { borderColor: colors.accent },
  radioDot: { width: 10, height: 10, borderRadius: 5, backgroundColor: colors.accent },
  doneIcon: { alignSelf: 'center', width: 56, height: 56, borderRadius: 28, backgroundColor: colors.accentSoft, alignItems: 'center', justifyContent: 'center' },
});
