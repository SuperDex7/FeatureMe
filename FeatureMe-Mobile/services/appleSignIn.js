// Sign in with Apple (iPhone only). Apple's sheet proves who it is; the server then logs them
// in, links it to their existing account (same email), or asks for a username first.
import { useEffect, useState } from 'react';
import { Platform } from 'react-native';
import * as AppleAuthentication from 'expo-apple-authentication';
import api, { errorMessage } from './api';
import { logInWithToken } from './session';

/** Whether this device can show Sign in with Apple (iOS 13+, not the web build) */
export function useAppleSignInAvailable() {
  const [available, setAvailable] = useState(false);
  useEffect(() => {
    if (Platform.OS !== 'ios') return undefined;
    let alive = true;
    AppleAuthentication.isAvailableAsync().then((a) => alive && setAvailable(a)).catch(() => {});
    return () => { alive = false; };
  }, []);
  return available;
}

/** Apple's sheet. Returns its credential, or null if they cancelled. */
async function askApple() {
  try {
    return await AppleAuthentication.signInAsync({
      requestedScopes: [
        AppleAuthentication.AppleAuthenticationScope.FULL_NAME,
        AppleAuthentication.AppleAuthenticationScope.EMAIL,
      ],
    });
  } catch (error) {
    if (error?.code === 'ERR_REQUEST_CANCELED') return null;
    throw error;
  }
}

const credentialBody = (c) => ({
  identityToken: c.identityToken,
  authorizationCode: c.authorizationCode,
  // Apple only shares the name the first time; used to suggest a username
  firstName: c.fullName?.givenName || undefined,
  lastName: c.fullName?.familyName || undefined,
});

/**
 * Signs in (or up) with Apple.
 * Returns { ok: true } (logged in), { cancelled: true }, { chooseUsername: { ticket, suggested } },
 * or { ok: false, error }.
 */
export async function signInWithApple() {
  let credential;
  try {
    credential = await askApple();
  } catch {
    return { ok: false, error: "Sign in with Apple didn't work. Try again." };
  }
  if (!credential) return { cancelled: true };
  try {
    const { data } = await api.post('/user/auth/apple', credentialBody(credential));
    if (data?.status === 'choose-username') {
      return { chooseUsername: { ticket: data.ticket, suggested: data.suggestedUserName || '' } };
    }
    return logInWithToken(data?.token);
  } catch (error) {
    return { ok: false, error: errorMessage(error, "Sign in with Apple didn't work. Try again.") };
  }
}

/** Finishes a new account with the username they picked, and logs in */
export async function finishAppleSignup(ticket, userName) {
  const { data } = await api.post('/user/auth/apple/create', { ticket, userName: userName.trim() });
  return logInWithToken(data?.token);
}

// ---- Settings: ways to sign in -------------------------------------------

/** { apple: bool, password: bool, email } */
export const getSignInMethods = () => api.get('/user/sign-in-methods').then((r) => r.data || {});

/** Adds Sign in with Apple to the logged-in account. Returns false if they cancelled. */
export async function linkApple() {
  const credential = await askApple();
  if (!credential) return false;
  await api.post('/user/apple/link', credentialBody(credential));
  return true;
}

export const unlinkApple = () => api.delete('/user/apple/link');
