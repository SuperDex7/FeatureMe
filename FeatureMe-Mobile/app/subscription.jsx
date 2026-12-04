// FeatureMe Plus. iPhone: Apple in-app purchase (Apple requires it for subscriptions).
// Android: Stripe checkout on featureme.co, as before.
import React, { useEffect, useState } from 'react';
import { Alert, AppState, Platform, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { router, useCanGoBack, useLocalSearchParams } from 'expo-router';
import * as WebBrowser from 'expo-web-browser';
import { LinearGradient } from 'expo-linear-gradient';
import { Screen } from '../components/Chrome';
import { Button, Card, Icon, Notice, ScreenHeader } from '../components/ui/kit';
import { brandGradient, colors, radius, space, type, fonts } from '../theme';
import api, { errorMessage } from '../services/api';
import iapService from '../services/iapService';
import { refreshMe, useSession } from '../services/session';
import { openPrivacy, openTerms } from '../utils/links';

const IOS = Platform.OS === 'ios';
const FALLBACK_PRICE = { monthly: '$5', yearly: '$50' };
const FEATURES = [
  { icon: 'upload-cloud', title: 'Bigger, better uploads', text: 'MP3 and WAV files up to 90 MB' },
  { icon: 'music', title: '6 demos on your profile', text: 'Free accounts get 3' },
  { icon: 'bar-chart-2', title: 'See who listened', text: 'Views and listener insights on your tracks' },
  { icon: 'star', title: 'Plus Spotlight', text: 'Get featured where everyone discovers music' },
  { icon: 'image', title: 'GIF picture and banner', text: 'Animated profile picture and banner' },
  { icon: 'link', title: 'Links on your profile', text: 'Instagram, Spotify, YouTube and more' },
  { icon: 'award', title: 'Plus logo', text: 'A badge next to your name' },
];

export default function Subscription() {
  const params = useLocalSearchParams();
  const { user: me } = useSession();
  const plus = me?.role === 'USERPLUS';
  const canGoBack = useCanGoBack();
  const [cycle, setCycle] = useState('yearly');
  const [prices, setPrices] = useState(FALLBACK_PRICE);
  const [busy, setBusy] = useState(null); // 'buy' | 'restore' | 'cancel'
  const [message, setMessage] = useState(() => { // { tone, text }
    if (params.success) return { tone: 'info', text: 'Payment received. Your Plus features turn on within a minute.' };
    if (params.canceled) return { tone: 'info', text: 'Checkout was cancelled. You can try again any time.' };
    return null;
  });

  // iPhone: load the App Store prices
  useEffect(() => {
    if (!IOS) return undefined;
    let alive = true;
    iapService.initialize()
      .then(() => {
        if (!alive) return;
        const monthly = iapService.getProduct(iapService.getProductId('monthly'));
        const yearly = iapService.getProduct(iapService.getProductId('yearly'));
        setPrices({ monthly: monthly?.localizedPrice || FALLBACK_PRICE.monthly, yearly: yearly?.localizedPrice || FALLBACK_PRICE.yearly });
      })
      .catch(() => {}); // the Subscribe button retries
    return () => { alive = false; };
  }, []);

  // Coming back from Stripe checkout (Android) or a deep link: check the plan again
  useEffect(() => {
    refreshMe().catch(() => {});
    const sub = AppState.addEventListener('change', (s) => { if (s === 'active') refreshMe().catch(() => {}); });
    return () => sub.remove();
  }, []);

  const buyApple = async () => {
    const productId = iapService.getProductId(cycle);
    setBusy('buy');
    setMessage(null);
    try {
      if (!iapService.getProduct(productId)) {
        iapService.cleanup();
        await iapService.initialize();
      }
      if (!iapService.getProduct(productId)) throw new Error("The App Store isn't responding. Check you're signed in to your Apple Account and try again.");
      const result = await iapService.purchaseSubscription(productId);
      if (result.success) {
        await refreshMe();
        setMessage({ tone: 'info', text: 'Welcome to FeatureMe Plus!' });
      } else if (result.pending) {
        setMessage({ tone: 'warning', text: 'Your purchase is waiting for approval. Plus turns on once it goes through.' });
      }
    } catch (err) {
      setMessage({ tone: 'danger', text: err.message || "The purchase didn't go through." });
    } finally {
      setBusy(null);
    }
  };

  const buyWeb = async () => {
    setBusy('buy');
    setMessage(null);
    try {
      const { data } = await api.post(cycle === 'yearly' ? '/payment/create-checkout-session-yearly' : '/payment/create-checkout-session');
      if (!data?.url) throw new Error("Couldn't start checkout. Try again.");
      await WebBrowser.openBrowserAsync(data.url, { toolbarColor: colors.bar, controlsColor: colors.accent });
      await refreshMe();
    } catch (err) {
      setMessage({ tone: 'danger', text: errorMessage(err, "Couldn't start checkout. Try again.") });
    } finally {
      setBusy(null);
    }
  };

  const restore = async () => {
    setBusy('restore');
    setMessage(null);
    try {
      const result = await iapService.restorePurchases();
      await refreshMe();
      if (!result.success) setMessage({ tone: 'danger', text: result.error || "Couldn't restore purchases." });
      else if (!result.purchases.length) setMessage({ tone: 'info', text: 'No active FeatureMe Plus subscription was found on this Apple Account.' });
      else setMessage({ tone: 'info', text: 'Your subscription was restored.' });
    } catch (err) {
      setMessage({ tone: 'danger', text: err.message || "Couldn't restore purchases." });
    } finally {
      setBusy(null);
    }
  };

  const manageApple = async () => {
    try {
      const { deepLinkToSubscriptions } = require('expo-iap');
      await deepLinkToSubscriptions({});
    } catch {
      WebBrowser.openBrowserAsync('https://apps.apple.com/account/subscriptions').catch(() => {});
    }
  };

  const cancelWeb = () => Alert.alert(
    'Cancel FeatureMe Plus?',
    'You keep Plus until the end of the period you paid for, then move to the free plan.',
    [
      { text: 'Keep Plus', style: 'cancel' },
      {
        text: 'Cancel Plus',
        style: 'destructive',
        onPress: async () => {
          setBusy('cancel');
          try {
            const { data } = await api.get('/payment/cancel-subscription');
            setMessage({ tone: data?.success ? 'info' : 'danger', text: data?.message || (data?.success ? 'Your subscription will end at the end of this period.' : "Couldn't cancel. If you subscribed on an iPhone, cancel in your Apple subscriptions.") });
          } catch (err) {
            setMessage({ tone: 'danger', text: errorMessage(err, "Couldn't cancel. Try again.") });
          } finally {
            setBusy(null);
          }
        },
      },
    ],
  );

  const yearlySaving = !IOS || prices.yearly === FALLBACK_PRICE.yearly ? 'Save $10' : 'Best value';

  return (
    <Screen player={false}>
      <ScreenHeader title="FeatureMe Plus" />
      <ScrollView contentContainerStyle={styles.content}>
        <LinearGradient colors={brandGradient} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={styles.hero}>
          <Icon name="zap" size={28} color="#fff" />
          <Text style={styles.heroTitle}>{plus ? "You're on Plus" : 'Do more with Plus'}</Text>
          <Text style={styles.heroText}>{plus ? 'Thanks for supporting FeatureMe.' : 'Better uploads, more reach and tools for serious artists.'}</Text>
        </LinearGradient>

        {message ? <Notice tone={message.tone} icon={message.tone === 'danger' ? 'alert-circle' : 'info'}>{message.text}</Notice> : null}

        <Card padded={false}>
          {FEATURES.map((f, i) => (
            <View key={f.title} style={[styles.feature, i > 0 && styles.divider]}>
              <View style={styles.featureIcon}><Icon name={f.icon} size={18} color={colors.premium} /></View>
              <View style={{ flex: 1 }}>
                <Text style={type.bodyStrong}>{f.title}</Text>
                <Text style={type.small}>{f.text}</Text>
              </View>
            </View>
          ))}
        </Card>

        {plus ? (
          <View style={{ gap: 10 }}>
            {IOS ? (
              <>
                <Button title="Manage subscription" icon="settings" variant="secondary" size="lg" onPress={manageApple} />
                <Text style={[type.small, { textAlign: 'center' }]}>Subscribed on an iPhone? Change or cancel it in your Apple subscriptions. Subscribed on the website? Manage it there.</Text>
              </>
            ) : (
              <Button title="Cancel Plus" variant="danger" size="lg" onPress={cancelWeb} loading={busy === 'cancel'} />
            )}
          </View>
        ) : (
          <View style={{ gap: 12 }}>
            <View style={styles.cycles} accessibilityRole="radiogroup">
              {[
                { key: 'monthly', label: 'Monthly', price: prices.monthly, per: '/month' },
                { key: 'yearly', label: 'Yearly', price: prices.yearly, per: '/year', tag: yearlySaving },
              ].map((c) => {
                const on = cycle === c.key;
                return (
                  <Pressable key={c.key} onPress={() => setCycle(c.key)} accessibilityRole="radio" accessibilityState={{ checked: on }} style={[styles.cycle, on && styles.cycleOn]}>
                    {c.tag ? <Text style={styles.tag}>{c.tag}</Text> : null}
                    <Text style={type.small}>{c.label}</Text>
                    <Text style={styles.price}>{c.price}<Text style={type.small}>{c.per}</Text></Text>
                  </Pressable>
                );
              })}
            </View>
            <Button
              title={IOS ? 'Subscribe' : 'Continue to checkout'}
              size="lg"
              onPress={IOS ? buyApple : buyWeb}
              loading={busy === 'buy'}
              disabled={Boolean(busy) && busy !== 'buy'}
            />
            {IOS ? (
              <>
                <Button title="Restore purchases" variant="ghost" onPress={restore} loading={busy === 'restore'} disabled={Boolean(busy)} />
                <Text style={[type.tiny, styles.legal]}>
                  Payment is charged to your Apple Account. The subscription renews automatically unless you cancel at least 24 hours before the end of the period. Manage or cancel it in your Apple Account settings.
                </Text>
              </>
            ) : (
              <Text style={[type.tiny, styles.legal]}>Checkout opens securely on featureme.co. Renews automatically; cancel any time.</Text>
            )}
          </View>
        )}

        <Text style={[type.tiny, styles.legal]}>
          <Text style={styles.link} onPress={openTerms} accessibilityRole="link">Terms of Service</Text>
          {'  ·  '}
          <Text style={styles.link} onPress={openPrivacy} accessibilityRole="link">Privacy Policy</Text>
        </Text>
        {!plus && !canGoBack ? <Button title="Not now" variant="ghost" onPress={() => router.replace('/feed')} /> : null}
      </ScrollView>
    </Screen>
  );
}

const styles = StyleSheet.create({
  content: { padding: space[4], gap: space[5], paddingBottom: space[10] },
  hero: { borderRadius: radius.lg, padding: space[5], gap: 6 },
  heroTitle: { color: '#fff', fontSize: 26, fontWeight: '800', letterSpacing: -0.4, fontFamily: fonts.display },
  heroText: { color: 'rgba(255,255,255,0.9)', fontSize: 15, lineHeight: 21, fontFamily: fonts.w400 },
  feature: { flexDirection: 'row', alignItems: 'center', gap: 12, padding: 14 },
  divider: { borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  featureIcon: { width: 36, height: 36, borderRadius: 18, backgroundColor: colors.premiumSoft, alignItems: 'center', justifyContent: 'center' },
  cycles: { flexDirection: 'row', gap: 10 },
  cycle: { flex: 1, padding: 14, borderRadius: radius.lg, borderWidth: 1.5, borderColor: colors.borderStrong, backgroundColor: colors.surface, gap: 4 },
  cycleOn: { borderColor: colors.accent, backgroundColor: colors.accentSoft },
  tag: { position: 'absolute', top: -10, right: 10, paddingHorizontal: 8, paddingVertical: 2, borderRadius: 8, overflow: 'hidden', backgroundColor: colors.premium, color: colors.bg, fontSize: 11, fontWeight: '700', fontFamily: fonts.w700 },
  price: { color: colors.text, fontSize: 24, fontWeight: '800', fontFamily: fonts.display },
  legal: { textAlign: 'center', lineHeight: 16 },
  link: { color: colors.accentText, textDecorationLine: 'underline' },
});
