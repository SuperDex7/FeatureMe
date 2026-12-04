import Header from "../Components/Header";
import Footer from "../Components/Footer";
import "../Styling/PrivacyPage.css";

// Change this whenever the terms change. A draft until a lawyer has read it.
const LAST_UPDATED = "December 4, 2026";

function TermsPage() {
  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <article className="fm-legal">
          <h1>Terms of Service</h1>
          <p className="fm-legal__updated">Last updated: {LAST_UPDATED}</p>

          <section>
            <h2>1. About these terms</h2>
            <p>
              These terms cover your use of FeatureMe, on the website and in our apps. By creating an account or using FeatureMe, you agree to them. If you sell on FeatureMe, the <a href="/seller-terms">seller terms</a> also apply, and if you buy a licence, the <a href="/buyer-terms">buyer terms and refund policy</a> also apply. Where those say something different about selling or buying, they win. Our <a href="/privacy-policy">privacy policy</a> explains what we do with your information.
            </p>
          </section>

          <section>
            <h2>2. Your account</h2>
            <ul>
              <li>You must be at least 13 to use FeatureMe. If you&apos;re under 18, you need a parent or guardian&apos;s permission. You must be at least 18 to sell or to receive a share of sales.</li>
              <li>Give us accurate details, keep your password to yourself, and tell us if you think someone else is using your account. You&apos;re responsible for what happens on your account.</li>
              <li>One person per account. Don&apos;t pretend to be someone else, or take a username to mislead people.</li>
              <li>You can delete your account at any time in your profile settings. The <a href="/privacy-policy">privacy policy</a> says what&apos;s kept afterwards.</li>
            </ul>
          </section>

          <section>
            <h2>3. What you post</h2>
            <ul>
              <li>You keep ownership of the music, images, text and other things you upload. We call all of it &ldquo;your content&rdquo;.</li>
              <li>You give FeatureMe a worldwide, non-exclusive, royalty-free licence to store, copy, convert (for example, making previews and smaller files), display, stream and share your content on FeatureMe and in our apps, and to show it when we promote FeatureMe. This lasts until you delete the content or your account, except for content other people have bought a licence to, copies we must keep by law, and anything others have already shared in messages.</li>
              <li>Only post what you have the right to post. That means you made it or have permission, including for samples, vocals and artwork.</li>
              <li>Free downloads: if you let people download a post for free, they may download it to listen to and to collaborate with you. That doesn&apos;t give them a licence to release it or use it commercially. That needs your permission, or a licence bought under the <a href="/buyer-terms">buyer terms</a>.</li>
              <li>Features: tagging an artist on a post sends them a request. They&apos;re only shown as featured if they accept. Any share of sales you offer them is set when you post and can&apos;t be changed after they accept (see the <a href="/seller-terms">seller terms</a>).</li>
            </ul>
          </section>

          <section>
            <h2>4. Rules</h2>
            <p>Don&apos;t use FeatureMe to:</p>
            <ul>
              <li>post or sell anything you don&apos;t have the rights to, or that infringes someone else&apos;s copyright, trademark or other rights;</li>
              <li>harass, threaten, bully or impersonate anyone, or post hateful, sexually explicit or violent content;</li>
              <li>post anything illegal, or anything that exploits or endangers children;</li>
              <li>send spam, scams or misleading links, or fake likes, views, follows or downloads;</li>
              <li>get around download limits, paywalls or sale protections, or access files you haven&apos;t paid for;</li>
              <li>scrape FeatureMe, overload or attack it, or try to get into accounts or systems that aren&apos;t yours; or</li>
              <li>help anyone else do any of these.</li>
            </ul>
            <p>
              <strong>There&apos;s no tolerance for objectionable content or abusive users.</strong> We review reports within 24 hours.
              Content that breaks these rules is removed, and the accounts behind it can be timed out or banned, without notice when it&apos;s serious.
            </p>
          </section>

          <section>
            <h2>5. Copyright complaints</h2>
            <p>
              If you think something on FeatureMe infringes your copyright, email <a href="mailto:therealfeatureme@gmail.com">therealfeatureme@gmail.com</a> with: your contact details; what you own; a link to the post or content; a statement that you believe in good faith the use isn&apos;t authorised; a statement that your notice is accurate and, under penalty of perjury, that you&apos;re the owner or allowed to act for them; and your physical or electronic signature. We&apos;ll remove or disable it if appropriate and let the person who posted it know. If your content was removed and you believe that was a mistake, you can send us a counter-notice. We close the accounts of people who repeatedly infringe.
            </p>
          </section>

          <section>
            <h2>6. FeatureMe Plus</h2>
            <ul>
              <li>Plus is a paid subscription, monthly or yearly, that adds the features listed on the <a href="/subscription">Plus page</a>. Prices are shown before you pay.</li>
              <li>It renews automatically at the end of each period until you cancel. On the web, you pay through Stripe and can cancel on the Plus page. In the iPhone app, you pay through Apple and manage the subscription in your Apple ID settings, under Apple&apos;s terms.</li>
              <li>When you cancel, you keep Plus until the end of the period you&apos;ve paid for, then your account moves to Free. Your posts stay up. Payments aren&apos;t refunded for part of a period, except where the law says otherwise. Refunds for subscriptions bought through Apple are handled by Apple.</li>
              <li>We may change Plus features or prices. A new price applies from your next renewal after we tell you, and you can cancel before then.</li>
            </ul>
          </section>

          <section>
            <h2>7. Buying and selling</h2>
            <p>
              Creators can sell licences to their posts. Sellers agree to the <a href="/seller-terms">seller terms</a>, and buyers to the <a href="/buyer-terms">buyer terms and refund policy</a>. Payments and payouts are handled by Stripe. A licence is an agreement between the buyer and the creator; FeatureMe runs the platform and handles payments for it.
            </p>
          </section>

          <section>
            <h2>8. Messages and other people</h2>
            <p>
              You&apos;re responsible for what you send in messages and comments. Collaborations, splits or deals you agree with other people outside FeatureMe&apos;s selling features are between you and them. To report a post, comment, profile or message, use Report in its &ldquo;&hellip;&rdquo; menu. You can also block anyone: they won&apos;t be able to message you, follow you, comment on or like your posts, or feature you, and you won&apos;t see their posts, comments or messages.
            </p>
          </section>

          <section>
            <h2>9. Suspending or closing accounts</h2>
            <p>
              We can remove content, take posts off sale, or suspend or close accounts that break these terms, put others at risk, or expose FeatureMe to legal claims. Where we reasonably can, we&apos;ll tell you why. Closing your account doesn&apos;t cancel licences you&apos;ve already sold or bought.
            </p>
          </section>

          <section>
            <h2>10. Changes to FeatureMe and these terms</h2>
            <p>
              We may change, add or remove features. If we change these terms in a way that matters, we&apos;ll update the date above and tell you on FeatureMe or by email before the changes apply. If you keep using FeatureMe after that, you accept the new terms; if you don&apos;t agree, you can delete your account.
            </p>
          </section>

          <section>
            <h2>11. Disclaimers</h2>
            <p>
              FeatureMe is provided &ldquo;as is&rdquo; and &ldquo;as available&rdquo;. We don&apos;t promise it will always be available or error-free, or that content posted by users is accurate, lawful or theirs to share. To the extent the law allows, we disclaim all warranties, including those of merchantability, fitness for a particular purpose and non-infringement. Keep your own copies of your files.
            </p>
          </section>

          <section>
            <h2>12. Limits on our liability</h2>
            <p>
              To the extent the law allows, FeatureMe isn&apos;t liable for indirect, incidental, special, consequential or punitive damages, or for lost profits, data or goodwill. Our total liability for any claim about FeatureMe is limited to the greater of $100 and what you paid FeatureMe in the 12 months before the claim. Some places don&apos;t allow these limits, so they may not all apply to you.
            </p>
          </section>

          <section>
            <h2>13. Your responsibility</h2>
            <p>
              If someone makes a claim against FeatureMe because of content you posted or because you broke these terms, you agree to cover FeatureMe&apos;s reasonable costs of that claim, including legal fees.
            </p>
          </section>

          <section>
            <h2>14. Law and disputes</h2>
            <p>
              These terms are governed by the laws of the Commonwealth of Massachusetts and the United States, without regard to conflict-of-law rules. Before bringing a claim, please contact us so we can try to sort it out. Claims are to be brought in the state or federal courts located in Massachusetts, unless the law where you live says otherwise.
            </p>
          </section>

          <section>
            <h2>15. Everything else</h2>
            <p>
              If part of these terms can&apos;t be enforced, the rest still applies. If we don&apos;t enforce something straight away, we can still enforce it later. You can&apos;t transfer your account or these terms to someone else; we may transfer them if FeatureMe is sold or merged.
            </p>
          </section>

          <section>
            <h2>16. Contact us</h2>
            <p>
              <strong>Email:</strong> <a href="mailto:therealfeatureme@gmail.com">therealfeatureme@gmail.com</a><br />
              <strong>Website:</strong> <a href="https://featureme.co">https://featureme.co</a>
            </p>
          </section>
        </article>
      </main>
      <Footer />
    </div>
  );
}

export default TermsPage;
