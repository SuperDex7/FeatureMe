# Selling posts: setup

Creators sell licences for their posts: Basic lease (MP3), Premium lease
(MP3 + WAV), Stems lease (MP3 + WAV + stems ZIP) and Exclusive rights, each
with its own price. Buyers pay the price plus a service fee, creators get 85%
of the price, and FeatureMe keeps 15% plus the service fee (which covers
Stripe's card fee). Payments use Stripe Connect (Express accounts and
destination charges).

The creator uploads one master (WAV or MP3). The server makes the public
preview (the full song at 128 kbps, or a 60-second clip) and the buyers' MP3
from it with ffmpeg, so the preview is always the song being sold. Buying the
exclusive takes the post off sale; while someone is checking it out, it's held
for them so two people can't buy it. When it sells, everyone else's open
checkouts for that post are closed, and anyone whose payment still lands after
it is refunded automatically. Checkout takes cards only (with Apple Pay and
Google Pay), since the service fee is sized for card fees. Creators change
prices or take a post off sale on the Selling page. Each purchase comes with a licence PDF
(standard template in `LicenseTier.java` and `LicensePdf.java`; have a lawyer
read it before launch). Creators' payouts are held for 7 days so refunds for
bad files can come out of the sale.

Creators can share their 85% with the artists featured on a post: a percentage
each, set when the post is made and shown before the artist accepts. It can't
change afterwards. Declining (or deleting the account) gives the share back to
the author. The post can't be bought until every feature request is answered
and everyone with a share has payouts set up. A split sale is charged to
FeatureMe's own Stripe account and each person is paid by a transfer when the
payment webhook arrives; a failed transfer makes the webhook fail, so Stripe
sends it again. Refunds and lost disputes reverse the transfers. A reversal
can fail if the artist's Stripe balance is too low; it's logged as
"REVERSE BY HAND if this keeps failing".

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
- `checkout.session.expired` (frees an exclusive nobody paid for)
- `charge.refunded`
- `charge.dispute.created`
- `charge.dispute.closed`

(Added to the live endpoint on December 2, 2026.)

Optional but recommended: add a **second endpoint** to the same URL with
"Listen to events on Connected accounts" turned on, sending
`account.updated`. Put its signing secret in `STRIPE_CONNECT_WEBHOOK_SECRET`.
Without it, a creator's "can sell" status is refreshed whenever they open the
Selling page, and checkout refuses creators Stripe has restricted.

For local testing with the Stripe CLI:

```
stripe listen --events checkout.session.completed,checkout.session.async_payment_succeeded,checkout.session.expired,charge.refunded,charge.dispute.created,charge.dispute.closed,account.updated --forward-to localhost:8080/api/payment/webhook --forward-connect-to localhost:8080/api/payment/webhook
```

## ffmpeg

The Docker image installs it. To run the backend on your own computer, install
it there too (`sudo apt install ffmpeg` in WSL, or `winget install ffmpeg` on
Windows) or point `FFMPEG_PATH` / `FFPROBE_PATH` at it. Without it, creating a
post for sale fails with "Audio processing isn't available right now".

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
| `payments.max-price-cents` | 500000 | $5,000.00 (per licence) |
| `payments.card-fee-percent` / `payments.card-fee-fixed-cents` | 4.4 / 30 | What the service fee is sized to cover |
| `payments.terms-checkbox` | false | Stripe's "I agree" tick box; see Terms |
| `STRIPE_CONNECT_WEBHOOK_SECRET` | empty | See step 2 |
| `FRONTEND_URL` | `https://featureme.co` | Where Stripe sends people back to |
| `REPORTS_EMAIL` | empty | Where "Not as described" reports are emailed (they're always saved in `purchase_reports`) |

## Terms

- Creators tick "I agree" on the Selling page (or while making a post) before
  they can sell. Each acceptance is kept in `seller_terms_acceptances` with the
  version and time. When the text of a terms page changes, change its version
  in `SaleTerms.java` and `react-feature/src/constants/saleTerms.js` together;
  creators then agree again before selling anything new.
- Buyers see "By buying, you agree..." next to the buy button. Stripe's own
  "I agree" tick box is off until you turn it on:
  1. In the Stripe dashboard, in the business's public details settings, set
     the terms of service URL to `https://featureme.co/buyer-terms`. Do it in
     the sandbox and in live mode.
  2. Set `payments.terms-checkbox=true` in `application.properties`.

  Do step 1 first: Stripe refuses every checkout with the box on and no URL.
  Each purchase then saves the version ticked (`acceptedTermsVersion`).

## Refunds and disputes

- Refund from the Stripe dashboard with **"Reverse the transfer"** and
  **"Refund application fee"** ticked, so the creator's share and FeatureMe's
  cut both come back. A full refund removes the buyer's files and licence and
  takes the sale off the post's count; refunding an exclusive puts the post
  back on sale.
- Buyer reports land in the `purchase_reports` collection (and `REPORTS_EMAIL`).
- With destination charges FeatureMe is responsible for chargebacks. An open
  dispute pauses the buyer's download; if it's lost, reverse the transfer to
  the creator from the dashboard.

## Before launch

- Have a lawyer read the licence template (`LicenseTier.java`), `/seller-terms`
  and `/buyer-terms`. They're drafts until then.
- Turn on the terms tick box (see Terms below).
- Sales tax on digital goods: consider turning on Stripe Tax.
- Payouts are US-only for now (accounts are created with country US).
- Uploads for sale can be up to 420 MB (150 MB master + 250 MB stems); nginx
  and Spring are set to match. If the site is ever put behind Cloudflare, its
  100 MB request limit would block big uploads.
- iPhone app: shows the price but no buy link (App Store rules); buying is on
  the web. The Android app links to the post on featureme.co.
