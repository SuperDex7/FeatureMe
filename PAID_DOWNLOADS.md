# Selling posts: setup

Creators can sell downloads of their posts. Buyers pay the price plus a service
fee, creators get 85% of the price, and FeatureMe keeps 15% plus the service
fee (which covers Stripe's card fee). Payments use Stripe Connect (Express
accounts and destination charges).

These steps are done once, in the Stripe and AWS dashboards, before turning it
on in production.

## 1. Stripe Connect

1. In the Stripe dashboard, open **Connect** and finish the platform setup
   (business details, platform profile). Choose **Express** accounts, with
   FeatureMe as a marketplace where creators sell digital goods.
2. Under **Connect → Settings → Branding**, add the FeatureMe name, icon and
   color; creators see this during sign-up.
3. Try it in **test mode** first: use test API keys, set up payouts with
   Stripe's test data, sell a post and buy it with card `4242 4242 4242 4242`.

## 2. Webhooks

The existing endpoint (`https://featureme.co/api/payment/webhook`) needs these
extra events, on top of the subscription ones it already has:

- `checkout.session.completed` (already there)
- `checkout.session.async_payment_succeeded`
- `charge.refunded`
- `charge.dispute.created`
- `charge.dispute.closed`

Optional but recommended: add a **second endpoint** to the same URL with
"Listen to events on Connected accounts" turned on, sending
`account.updated`. Put its signing secret in `STRIPE_CONNECT_WEBHOOK_SECRET`.
Without it, a creator's "can sell" status is refreshed whenever they open the
Selling page, and checkout refuses creators Stripe has restricted.

## 3. Lock the private files in S3

Paid files are uploaded under `private/` in the `featuremellc` bucket and are
only handed out as 5-minute signed links. The file names are random and never
sent to clients, but the bucket's public-read policy must not cover this
prefix. Add this statement to the bucket policy (replace the account id). It
blocks anonymous reads of `private/` while signed links from the app's IAM
user keep working:

```json
{
  "Sid": "NoPublicReadOfPaidFiles",
  "Effect": "Deny",
  "Principal": "*",
  "Action": "s3:GetObject",
  "Resource": "arn:aws:s3:::featuremellc/private/*",
  "Condition": { "StringNotEquals": { "aws:PrincipalAccount": "YOUR_AWS_ACCOUNT_ID" } }
}
```

To check, open `https://featuremellc.s3.us-east-2.amazonaws.com/private/anything`
in a private window. It should say Access Denied, not NoSuchKey.

## 4. Settings

All optional (defaults shown), in `application.properties` or the environment:

| Setting | Default | |
|---|---|---|
| `payments.platform-fee-percent` | 15 | FeatureMe's cut of the price |
| `payments.min-price-cents` | 300 | $3.00 |
| `payments.max-price-cents` | 50000 | $500.00 |
| `payments.card-fee-percent` / `payments.card-fee-fixed-cents` | 4.4 / 30 | What the service fee is sized to cover |
| `STRIPE_CONNECT_WEBHOOK_SECRET` | empty | See step 2 |
| `FRONTEND_URL` | `https://featureme.co` | Where Stripe sends people back to |

## Refunds and disputes

- Refund from the Stripe dashboard with **"Reverse the transfer"** and
  **"Refund application fee"** ticked, so the creator's share and FeatureMe's
  cut both come back. A full refund removes the buyer's download.
- With destination charges FeatureMe is responsible for chargebacks. An open
  dispute pauses the buyer's download; if it's lost, reverse the transfer to
  the creator from the dashboard.

## Before launch

- Seller terms: what licence buyers get, refunds policy, and that creators must
  own what they sell. Link them from the Selling page and the buy box.
- Sales tax on digital goods: consider turning on Stripe Tax.
- Payouts are US-only for now (accounts are created with country US).
- iPhone app: shows the price but no buy link (App Store rules); buying is on
  the web. The Android app links to the post on featureme.co.
