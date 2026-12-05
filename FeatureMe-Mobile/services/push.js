// Phone push notifications (sent by the server through Expo; see PushService on the server).
//
// The app never asks for permission at launch: people turn it on from the card in Activity
// and Messages, or in Settings > Notifications. Once allowed, this phone's push token is sent
// to the server whenever someone logs in, and removed when they log out.
import { useEffect, useState } from 'react';
import { Linking, Platform } from 'react-native';
import * as Notifications from 'expo-notifications';
import * as Device from 'expo-device';
import Constants from 'expo-constants';
import AsyncStorage from '@react-native-async-storage/async-storage';
import api from './api';
import { beforeLogOut, getSession, onAuthChange } from './session';

export const PUSH_SUPPORTED = Platform.OS !== 'web';
const PROMPT_DISMISSED_KEY = 'push_prompt_dismissed';

// The chat on screen right now: its messages aren't shown at all
let openChatId = null;
export function setOpenChat(chatId) {
  openChatId = chatId || null;
}

// ---- While the app is open: FeatureMe's own dropdown, not iPhone's banner ----
// iOS only asks the handler below while the app is open. Closed or in the
// background, pushes show as normal notifications.

const bannerListeners = new Set();
/** Calls listener({ id, title, body, url }) for each push that arrives while the app is open */
export function onInAppPush(listener) {
  bannerListeners.add(listener);
  return () => bannerListeners.delete(listener);
}

if (PUSH_SUPPORTED) {
  Notifications.setNotificationHandler({
    handleNotification: async () => ({
      shouldShowBanner: false, shouldShowList: false, shouldPlaySound: false, shouldSetBadge: false,
    }),
  });
  Notifications.addNotificationReceivedListener((notification) => {
    const content = notification?.request?.content || {};
    const data = content.data || {};
    if (data.chatId && data.chatId === openChatId) return; // you're reading that chat already
    if (!content.title && !content.body) return;
    const url = typeof data.url === 'string' && SCREEN.test(data.url) ? data.url : null;
    const banner = { id: notification.request.identifier, title: content.title || '', body: content.body || '', url };
    bannerListeners.forEach((l) => l(banner));
  });
}

// ---- Permission ------------------------------------------------------------

/** 'granted' | 'undetermined' (we can ask) | 'denied' (only iPhone Settings can change it) | 'unsupported' */
export async function pushPermission() {
  if (!PUSH_SUPPORTED || !Device.isDevice) return 'unsupported';
  const p = await Notifications.getPermissionsAsync();
  if (p.granted) return 'granted';
  return p.canAskAgain ? 'undetermined' : 'denied';
}

const permissionListeners = new Set();
const permissionChanged = (status) => permissionListeners.forEach((l) => l(status));

/** The permission, kept up to date while the screen is open */
export function usePushPermission() {
  const [status, setStatus] = useState(null);
  useEffect(() => {
    let alive = true;
    pushPermission().then((s) => alive && setStatus(s)).catch(() => alive && setStatus('unsupported'));
    const listener = (s) => alive && setStatus(s);
    permissionListeners.add(listener);
    return () => {
      alive = false;
      permissionListeners.delete(listener);
    };
  }, []);
  return status;
}

/** Shows Apple's "Allow notifications?" (or opens Settings if they said no before). Returns the new status. */
export async function turnOnPush() {
  const before = await pushPermission();
  if (before === 'denied') {
    await Linking.openSettings();
    return before;
  }
  if (before === 'unsupported') return before;
  if (before !== 'granted') await Notifications.requestPermissionsAsync();
  const after = await pushPermission();
  permissionChanged(after);
  if (after === 'granted') await registerDevice().catch(() => {});
  return after;
}

// ---- This phone's token ------------------------------------------------------

let registeredToken = null;

async function deviceToken() {
  const projectId = Constants.expoConfig?.extra?.eas?.projectId ?? Constants.easConfig?.projectId;
  const { data } = await Notifications.getExpoPushTokenAsync(projectId ? { projectId } : undefined);
  return data;
}

/** Sends this phone's push token to the server, if notifications are allowed */
export async function registerDevice() {
  if (getSession().status !== 'in') return;
  if ((await pushPermission()) !== 'granted') return;
  const token = await deviceToken();
  await api.post('/push/token', { token, platform: Platform.OS });
  registeredToken = token;
}

if (PUSH_SUPPORTED) {
  // Logged in (or the app opened logged in): make sure the server has this phone
  onAuthChange((state) => {
    if (state.status === 'in' && state.user) registerDevice().catch(() => {});
  });
  // Logging out: this phone stops getting that account's pushes
  beforeLogOut(async () => {
    const token = registeredToken || (await deviceToken().catch(() => null));
    registeredToken = null;
    if (token) await api.delete('/push/token', { data: { token } });
  });
}

// ---- The "turn on notifications" card --------------------------------------

export const pushPromptDismissed = () => AsyncStorage.getItem(PROMPT_DISMISSED_KEY).then((v) => v === '1').catch(() => false);
export const dismissPushPrompt = () => AsyncStorage.setItem(PROMPT_DISMISSED_KEY, '1').catch(() => {});

// ---- Settings ---------------------------------------------------------------

export const getPushSettings = () => api.get('/push/settings').then((r) => r.data || {});
export const updatePushSettings = (changes) => api.put('/push/settings', changes).then((r) => r.data || {});

// ---- Opening the screen a push is about ------------------------------------

const SCREEN = /^\/(post|chat|profile)\/[^/?#]+$|^\/activity(\?tab=(requests|notifications))?$/;

/** The push they last tapped (opened the app with, or tapped while it was open) */
export const useLastPushTapped = PUSH_SUPPORTED ? Notifications.useLastNotificationResponse : () => null;

/** The app screen a tapped push should open, or null */
export function screenForPush(response) {
  const url = response?.notification?.request?.content?.data?.url;
  return typeof url === 'string' && SCREEN.test(url) ? url : null;
}
