// Reads app.json, then adds what depends on settings filled in later.
//
// Sign in with Google needs the iOS OAuth client ID from Google Cloud
// (extra.googleIosClientId in app.json, e.g. "1234-abc.apps.googleusercontent.com").
// Its plugin registers the reversed ID as a URL scheme, so Google can hand the sign-in
// back to the app. Until the ID is filled in the plugin is left out (the build would
// fail without it) and the Google button stays hidden. Changing it needs a new eas build.
module.exports = ({ config }) => {
  const clientId = (config.extra?.googleIosClientId || '').trim();
  if (!clientId) return config;
  const iosUrlScheme = `com.googleusercontent.apps.${clientId.replace(/\.apps\.googleusercontent\.com$/, '')}`;
  return {
    ...config,
    plugins: [...(config.plugins || []), ['@react-native-google-signin/google-signin', { iosUrlScheme }]],
  };
};
