import axios from 'axios';
import AsyncStorage from '@react-native-async-storage/async-storage';
import Constants from 'expo-constants';

// Development builds talk to the backend on your computer; store builds to featureme.co.
// In development the computer's address comes from where the app's code was loaded
// (npx expo start), so it follows your PC when its address changes. With --tunnel that
// isn't your PC, so DEV_FALLBACK_HOST is used: set it to the PC's IPv4 address (ipconfig).
const DEV_FALLBACK_HOST = '192.168.1.69';

function devServer() {
  const host = (Constants.expoConfig?.hostUri || '').split(':')[0];
  const isAddress = /^\d{1,3}(\.\d{1,3}){3}$/.test(host) || host === 'localhost';
  return `http://${isAddress ? host : DEV_FALLBACK_HOST}:8080`;
}

export const SERVER_URL = __DEV__ ? devServer() : 'https://featureme.co';
export const API_BASE_URL = `${SERVER_URL}/api`;
export const SOCKET_URL = `${SERVER_URL}/ws`;
export const WEBSITE_URL = 'https://featureme.co';

const TOKEN_KEY = 'authToken';

const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: 60000, // slow networks and big lists
  headers: { 'Content-Type': 'application/json' },
});

export const getToken = () => AsyncStorage.getItem(TOKEN_KEY);
export const saveToken = (token) => AsyncStorage.setItem(TOKEN_KEY, token);
export async function clearToken() {
  await AsyncStorage.removeItem(TOKEN_KEY);
  delete api.defaults.headers.common.Authorization;
}

api.interceptors.request.use(async (config) => {
  // Let the platform set the multipart boundary
  if (typeof FormData !== 'undefined' && config.data instanceof FormData) {
    delete config.headers['Content-Type'];
  }
  try {
    const token = await getToken();
    if (token) config.headers.Authorization = `Bearer ${token}`;
  } catch {
    // No stored login: send the request without one
  }
  return config;
});

// The session store registers here, so this file doesn't import it (that would be circular)
let sessionEndedHandler = null;
export function onSessionEnded(handler) {
  sessionEndedHandler = handler;
}

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    // A 401 on a request that carried a login means the server no longer accepts it
    // (expired, or the account is gone). Every other error (403, 404, 500, offline)
    // belongs to the screen that made the request and must not log anyone out.
    const url = error.config?.url || '';
    const sentToken = Boolean(error.config?.headers?.Authorization);
    if (error.response?.status === 401 && sentToken && !url.includes('/user/auth/')) {
      await clearToken();
      sessionEndedHandler?.();
    }
    return Promise.reject(error);
  }
);

/** A sentence to show for a failed request */
export function errorMessage(error, fallback = 'Something went wrong. Try again.') {
  const data = error?.response?.data;
  if (data && typeof data === 'object' && typeof data.error === 'string') {
    return data.error.replace(/^Error:\s*/, '');
  }
  if (typeof data === 'string' && data.length > 0 && data.length < 200 && !data.trim().startsWith('<')) {
    return data.replace(/^Error:\s*/, '');
  }
  if (!error?.response) {
    if (error?.code === 'ECONNABORTED') return 'That took too long. Check your connection and try again.';
    return "Couldn't reach FeatureMe. Check your connection and try again.";
  }
  return fallback;
}

export default api;
