import {
  initConnection,
  endConnection,
  fetchProducts,
  requestPurchase,
  finishTransaction,
  getAvailablePurchases,
  purchaseUpdatedListener,
  purchaseErrorListener,
} from 'expo-iap';
import { Platform } from 'react-native';
import api from './api';

// Product IDs - These need to match what you configure in App Store Connect
// Format: com.featureme.app.plus.monthly, com.featureme.app.plus.yearly
const PRODUCT_IDS = {
  ios: {
    monthly: 'com.featureme.app.plus.monthly',
    yearly: 'com.featureme.app.plus.yearly',
  },
  android: {
    monthly: 'com.featureme.app.plus.monthly',
    yearly: 'com.featureme.app.plus.yearly',
  },
};

// Explicit export for Apple's static analysis - product IDs must be visible as string literals
// This ensures Apple can detect the IAP products in the binary during review
export const IOS_PRODUCT_IDS = [
  'com.featureme.app.plus.monthly',
  'com.featureme.app.plus.yearly',
];

// Licences for posts are consumables: com.featureme.app.licence.<US price in cents>.
// The server picks the product for each licence (GET /purchases/apple/quote/:postId).
const LICENCE_PREFIX = 'com.featureme.app.licence.';
export const isLicenceProduct = (id) => typeof id === 'string' && id.startsWith(LICENCE_PREFIX);

class IAPService {
  constructor() {
    this.products = [];
    // Licence products StoreKit has loaded: id -> localized price ("$24.99", "24,99 €")
    this.licencePrices = {};
    this.purchaseUpdateSubscription = null;
    this.purchaseErrorSubscription = null;
    // The purchase the sheet is open for: { productId, resolve, reject }
    this.pendingPurchase = null;
    this.isInitialized = false;
  }

  /**
   * Initialize IAP service and load products
   */
  async initialize() {
    try {
      // Always reset state before initializing to ensure clean connection
      if (this.isInitialized) {
        try {
          await endConnection();
        } catch (e) {
          // Ignore cleanup errors
        }
        this.isInitialized = false;
        this.products = [];
      }

      // Note: IAP requires native code, so it won't work in Expo Go
      // Users need to use a development build (EAS Build) or production build

      
      // Get product IDs based on platform
      const productIds = Platform.OS === 'ios' 
        ? Object.values(PRODUCT_IDS.ios)
        : Object.values(PRODUCT_IDS.android);
      

      // Connect to store with timeout
      // expo-iap uses StoreKit 2: every purchase carries Apple's signed
      // transaction (purchaseToken), which the server verifies itself
      const connectionPromise = initConnection();
      const timeoutPromise = new Promise((_, reject) => 
        setTimeout(() => reject(new Error('Connection timeout after 10s')), 10000)
      );
      
      await Promise.race([connectionPromise, timeoutPromise]);

      // Load available products with timeout
      // StoreKit sometimes fails the first request with "Couldn't communicate with a
      // helper application" (its background service was busy or restarting): try again once
      const loadProducts = () => fetchProducts({ skus: productIds, type: 'subs' })
        .catch(async (err) => {
          if (err?.code !== 'query-product') throw err;
          await new Promise((resolve) => setTimeout(resolve, 1500));
          return fetchProducts({ skus: productIds, type: 'subs' });
        });
      const productsPromise = loadProducts()
        // The screen reads the older field names
        .then((items) => (items || []).map((item) => ({
          ...item,
          productId: item.id,
          localizedTitle: item.displayName || item.title,
          localizedPrice: item.displayPrice,
        })));
      const productsTimeoutPromise = new Promise((_, reject) => 
        setTimeout(() => reject(new Error('Products fetch timeout after 10s')), 10000)
      );
      
      const products = await Promise.race([productsPromise, productsTimeoutPromise]);
      
      this.products = products;
      this.isInitialized = true;
      this.listenForTransactions();

      if (products.length === 0 && __DEV__) {
        // Check: product IDs match App Store Connect, products are approved and
        // attached to this version, and a sandbox Apple Account is signed in
        console.warn('[IAP] No products returned for', productIds);
      }

      return { success: true, products };
    } catch (error) {
      console.error('[IAP] ✗ Initialization failed');
      console.error('[IAP] Error code:', error.code);
      console.error('[IAP] Error message:', error.message);
      console.error('[IAP] Full error:', JSON.stringify(error, null, 2));
      
      // Clean up connection if it was partially established
      try {
        if (this.isInitialized) {
          await endConnection();
          this.isInitialized = false;
        }
      } catch (cleanupError) {
        // Ignore cleanup errors
      }
      
      // Reset state
      this.products = [];
      this.isInitialized = false;
      
      // Provide more specific error messages with diagnostic info
      let errorMessage = error.message || 'IAP initialization failed';
      let diagnosticInfo = '';
      
      if (error.code === 'E_SERVICE_ERROR' || error.message?.includes('E_SERVICE_ERROR') || error.message?.includes('Service unavailable')) {
        errorMessage = 'App Store service unavailable. Please check your connection and try again.';
        diagnosticInfo = 'Service error - App Store servers may be down or unreachable.';
      } else if (error.code === 'E_NETWORK_ERROR' || error.message?.includes('E_NETWORK_ERROR') || error.message?.includes('timeout')) {
        errorMessage = 'Network error. Please check your connection and try again.';
        diagnosticInfo = 'Network/timeout error - Check internet connection.';
      } else if (error.code === 'E_ITEM_UNAVAILABLE' || error.message?.includes('not available') || error.message?.includes('unavailable')) {
        errorMessage = 'In-app purchases are not available. Please ensure products are configured in App Store Connect.';
        diagnosticInfo = 'Products unavailable - Check: 1) Product IDs match, 2) Products approved, 3) Associated with app version, 4) Sandbox account signed in.';
      } else if (error.code === 'E_USER_ERROR' || error.message?.includes('user')) {
        errorMessage = 'Unable to connect to App Store. Please sign in to your Apple ID and try again.';
        diagnosticInfo = 'User error - Sign in to Apple ID (sandbox account for TestFlight).';
      } else if (error.message?.includes('timeout')) {
        errorMessage = 'Connection timeout. Please check your connection and try again.';
        diagnosticInfo = 'Timeout - App Store servers took too long to respond.';
      }
      
      console.error('[IAP] Diagnostic:', diagnosticInfo);
      
      return { success: false, error: errorMessage, diagnostic: diagnosticInfo };
    }
  }


  /**
   * Get available subscription products
   */
  getProducts() {
    return this.products;
  }

  /**
   * Get product by ID
   */
  getProduct(productId) {
    return this.products.find(p => p.productId === productId);
  }

  /**
   * Purchase a subscription.
   * Resolves { success: true } once the server has verified the purchase and
   * given Plus; { success: false, cancelled: true } if the user backs out.
   */
  async purchaseSubscription(productId) {
    if (!this.isInitialized) {
      await this.initialize();
    }
    if (!this.getProduct(productId)) {
      throw new Error(`Product ${productId} not found`);
    }
    if (this.pendingPurchase) {
      throw new Error('A purchase is already in progress');
    }

    // The outcome arrives through the purchase listeners (see listenForTransactions)
    return new Promise((resolve, reject) => {
      this.pendingPurchase = { productId, resolve, reject };
      requestPurchase({ request: { apple: { sku: productId } }, type: 'subs' })
        .catch((error) => this.settlePurchaseError(error));
    });
  }

  settlePurchaseError(error) {
    const pending = this.pendingPurchase;
    if (!pending) return;
    this.pendingPurchase = null;
    switch (error?.code) {
      case 'user-cancelled':
        pending.resolve({ success: false, error: 'Purchase cancelled', cancelled: true });
        break;
      case 'pending':
      case 'deferred-payment':
        pending.resolve({ success: false, error: 'Purchase is pending approval', pending: true });
        break;
      case 'network-error':
        pending.reject(new Error('Network error. Please check your connection.'));
        break;
      case 'service-error':
        pending.reject(new Error('Service error. Please try again later.'));
        break;
      default:
        pending.reject(new Error(error?.message || 'Purchase failed'));
    }
  }

  /**
   * Send a purchase to the server and, once it has given Plus, tell the App
   * Store it's delivered. Unverified purchases stay unfinished so StoreKit
   * offers them again next time.
   */
  async deliver(purchase) {
    if (isLicenceProduct(purchase.productId)) return this.deliverLicence(purchase);
    const validationResult = await this.validateReceipt(purchase);
    if (validationResult.success) {
      try {
        await finishTransaction({ purchase, isConsumable: false });
      } catch (error) {
        console.warn('[IAP] finishTransaction failed:', error?.message);
      }
    }
    return validationResult;
  }

  /**
   * Every purchase arrives here: the one the purchase sheet is open for, and
   * ones that complete outside it (Ask to Buy approval, a purchase
   * interrupted by the app closing, renewals while the app runs).
   */
  listenForTransactions() {
    if (this.purchaseUpdateSubscription) return;
    this.purchaseUpdateSubscription = purchaseUpdatedListener(async (purchase) => {
      const pending = this.pendingPurchase?.productId === purchase.productId ? this.pendingPurchase : null;
      if (pending) this.pendingPurchase = null;

      if (purchase.purchaseState === 'pending') {
        pending?.resolve({ success: false, error: 'Purchase is pending approval', pending: true });
        return;
      }
      try {
        const result = await this.deliver(purchase);
        if (!pending) return;
        if (result.success) pending.resolve({ success: true, purchase, data: result.data });
        else pending.reject(new Error(result.error || 'Purchase could not be verified'));
      } catch (error) {
        if (pending) pending.reject(error);
        else console.warn('[IAP] Background purchase not delivered:', error?.message);
      }
    });
    this.purchaseErrorSubscription = purchaseErrorListener((error) => this.settlePurchaseError(error));
  }

  /**
   * Restore previous purchases: the current App Store entitlements, each with
   * Apple's signed transaction
   */
  async restorePurchases() {
    try {
      if (!this.isInitialized) {
        await this.initialize();
      }

      const purchases = await getAvailablePurchases();

      const validatedPurchases = [];
      let lastError = null;
      for (const purchase of purchases) {
        const validationResult = await this.deliver(purchase);
        if (validationResult.success) {
          validatedPurchases.push(purchase);
        } else {
          lastError = validationResult.error;
        }
      }

      if (purchases.length > 0 && validatedPurchases.length === 0 && lastError) {
        return { success: false, error: lastError, purchases: [] };
      }
      return { success: true, purchases: validatedPurchases };
    } catch (error) {
      console.error('Restore purchases error:', error);
      return { success: false, error: error.message };
    }
  }

  /**
   * Ask the server to verify a purchase and give Plus
   */
  async validateReceipt(purchase) {
    try {
      // StoreKit 2: Apple's signed transaction (JWS), verified by the server
      const signedTransaction = purchase?.purchaseToken;
      if (!signedTransaction) {
        return { success: false, error: 'Purchase is missing its App Store signature' };
      }

      const response = await api.post('/payment/validate-receipt', {
        platform: Platform.OS,
        signedTransaction,
        productId: purchase.productId,
        transactionId: purchase.id,
      });

      if (response.data && response.data.success) {
        return { success: true, data: response.data };
      } else {
        return { 
          success: false, 
          error: response.data?.message || response.data?.error || 'Receipt validation failed' 
        };
      }
    } catch (error) {
      console.error('Receipt validation error:', error);
      
      // Provide more specific error messages
      let errorMessage = 'Receipt validation failed';
      
      if (error.response) {
        // Server responded with error
        errorMessage = error.response.data?.message || 
                      error.response.data?.error || 
                      `Server error: ${error.response.status}`;
      } else if (error.request) {
        // Request was made but no response
        errorMessage = 'Network error. Please check your connection.';
      } else {
        // Other error
        errorMessage = error.message || 'Validation failed';
      }
      
      return { success: false, error: errorMessage };
    }
  }

  // ---- Licences ------------------------------------------------------------

  async ensureConnected() {
    if (!this.isInitialized) await this.initialize();
  }

  /** Loads licence products from the App Store. Returns { productId: localized price } for the ones that exist. */
  async loadLicencePrices(productIds) {
    const wanted = [...new Set(productIds.filter(isLicenceProduct))];
    if (!wanted.length) return {};
    await this.ensureConnected();
    const missing = wanted.filter((id) => !this.licencePrices[id]);
    if (missing.length) {
      const items = await fetchProducts({ skus: missing, type: 'in-app' });
      (items || []).forEach((item) => { this.licencePrices[item.id] = item.displayPrice; });
    }
    const prices = {};
    wanted.forEach((id) => { if (this.licencePrices[id]) prices[id] = this.licencePrices[id]; });
    return prices;
  }

  /**
   * Buys a licence. appAccountToken comes from the server's offer, so the
   * server can match Apple's transaction to the post and licence.
   * Resolves { success: true, data: { purchaseId, postId, tier } } once the server has recorded it,
   * or { success: false, cancelled | pending: true }.
   */
  async purchaseLicence(productId, appAccountToken) {
    const prices = await this.loadLicencePrices([productId]);
    if (!prices[productId]) {
      throw new Error("This licence isn't available in the App Store yet. Try again later.");
    }
    if (this.pendingPurchase) {
      throw new Error('A purchase is already in progress');
    }
    return new Promise((resolve, reject) => {
      this.pendingPurchase = { productId, resolve, reject };
      requestPurchase({ request: { apple: { sku: productId, appAccountToken } }, type: 'in-app' })
        .catch((error) => this.settlePurchaseError(error));
    });
  }

  /**
   * Sends a licence purchase to the server and, once it's recorded, tells
   * the App Store it's delivered. If the server can't take it yet (offline,
   * logged into another account) it stays unfinished and StoreKit offers it
   * again, so the buyer never pays without getting the licence.
   */
  async deliverLicence(purchase) {
    try {
      const { data } = await api.post('/purchases/apple/complete', { signedTransaction: purchase.purchaseToken });
      try {
        await finishTransaction({ purchase, isConsumable: true });
      } catch {
        // Recorded already; StoreKit will offer it again and the server answers the same
      }
      return { success: true, data };
    } catch (error) {
      return {
        success: false,
        error: error.response?.data?.error || "Your payment went through but we couldn't confirm the licence yet. "
          + 'Open the app again with a connection and it will finish.',
      };
    }
  }

  /** Licence purchases paid for but not yet delivered (the app closed, no connection): finish them now */
  async deliverUnfinishedLicences() {
    if (Platform.OS !== 'ios') return;
    try {
      await this.ensureConnected();
      const purchases = await getAvailablePurchases();
      for (const purchase of purchases || []) {
        if (isLicenceProduct(purchase.productId)) await this.deliverLicence(purchase);
      }
    } catch {
      // Tried again next launch
    }
  }

  /**
   * Get product ID for billing cycle
   */
  getProductId(billingCycle) {
    const platform = Platform.OS === 'ios' ? 'ios' : 'android';
    return PRODUCT_IDS[platform][billingCycle];
  }

  /**
   * Get diagnostic information about IAP state
   */
  getDiagnostics() {
    return {
      isInitialized: this.isInitialized,
      productsCount: this.products.length,
      productIds: Platform.OS === 'ios' ? Object.values(PRODUCT_IDS.ios) : Object.values(PRODUCT_IDS.android),
      products: this.products.map(p => ({
        productId: p.productId,
        title: p.localizedTitle,
        price: p.localizedPrice,
        available: true
      })),
      platform: Platform.OS
    };
  }

  /**
   * Clean up listeners and close connection
   */
  cleanup() {
    this.purchaseUpdateSubscription?.remove();
    this.purchaseUpdateSubscription = null;
    this.purchaseErrorSubscription?.remove();
    this.purchaseErrorSubscription = null;
    if (this.pendingPurchase) {
      this.pendingPurchase.resolve({ success: false, error: 'Purchase cancelled', cancelled: true });
      this.pendingPurchase = null;
    }
    if (this.isInitialized) {
      endConnection();
      this.isInitialized = false;
    }
  }
}

// Export singleton instance
export default new IAPService();

