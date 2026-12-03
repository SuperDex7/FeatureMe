import Header from "../Components/Header";
import Footer from "../Components/Footer";
import { SELLER_TERMS_VERSION, termsDate } from "../constants/saleTerms";
import "../Styling/PrivacyPage.css";

// Change SELLER_TERMS_VERSION (here and on the server) whenever this text changes
function SellerTermsPage() {
  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <article className="fm-legal">
          <h1>Seller terms</h1>
          <p className="fm-legal__updated">Last updated: {termsDate(SELLER_TERMS_VERSION)}</p>

          <section>
            <h2>1. What these terms cover</h2>
            <p>
              These terms apply when you sell licences for your music on FeatureMe (&quot;we,&quot; &quot;our,&quot; or &quot;us&quot;). You agree to them before your first sale. When you sell a licence, the agreement is between you and the buyer. FeatureMe runs the marketplace and the payment, but isn&apos;t a party to the licence.
            </p>
          </section>

          <section>
            <h2>2. Who can sell</h2>
            <ul>
              <li>You must be at least 18 and able to enter into a contract.</li>
              <li>You need a Stripe account, set up through FeatureMe, to be paid. Payouts are only available in the US for now. Stripe&apos;s own terms apply to that account.</li>
              <li>The details you give Stripe must be true and up to date.</li>
            </ul>
          </section>

          <section>
            <h2>3. What you can sell</h2>
            <p>By putting something on sale, you promise that:</p>
            <ul>
              <li>You made it, or you have permission from everyone who owns part of it to sell these licences. That includes co-producers, and any artists featured on it.</li>
              <li>It has no uncleared samples. Royalty-free loops and samples are fine only if their own licence lets you sell the result this way, including exclusively if you offer exclusive rights.</li>
              <li>It isn&apos;t covered by an earlier deal that stops you from selling these licences.</li>
              <li>The files are complete, working and what your post says they are. A WAV must be a real full-quality master, not a converted MP3.</li>
            </ul>
            <p>Don&apos;t sell anything that is illegal, or that copies someone else&apos;s music or pretends to be from someone else.</p>
          </section>

          <section>
            <h2>4. The licences</h2>
            <ul>
              <li>Each sale uses FeatureMe&apos;s standard licence for the tier the buyer picks. By selling a tier, you grant the buyer that licence on the terms shown on your post.</li>
              <li>Each buyer gets a copy of the licence as it was when they bought it. Changing your prices, deleting the post or closing your account doesn&apos;t end licences you&apos;ve already sold.</li>
              <li>You keep ownership of your music, and your songwriting and publishing share, as the licence says.</li>
            </ul>
            <h3>Sharing sales with featured artists</h3>
            <ul>
              <li>You can give artists featured on a post a percentage of your share of each sale. They see it before they accept, and it can&apos;t be changed afterwards.</li>
              <li>If you accept a share as a featured artist, these terms cover it too: you agree to the post being sold, and a refund takes back your part.</li>
              <li>A post with shares can&apos;t be bought until every artist with a share has set up payouts. If one of them deletes their account, their share of later sales goes to you.</li>
            </ul>
            <h3>Exclusive rights</h3>
            <ul>
              <li>When you sell exclusive rights, the post comes off sale. From then on you can&apos;t license or sell that music to anyone else, on FeatureMe or anywhere else.</li>
              <li>Leases you sold before the exclusive stay valid.</li>
              <li>Don&apos;t offer exclusive rights to something you&apos;ve already sold exclusively elsewhere. If you sell it exclusively elsewhere later, take it off sale here first.</li>
            </ul>
          </section>

          <section>
            <h2>5. What we do with your files</h2>
            <p>
              You let us store your files, make a public preview and an MP3 from your upload, play the preview on FeatureMe, and give buyers the files their licence includes. We keep the files available to buyers after you take a post off sale.
            </p>
          </section>

          <section>
            <h2>6. Prices, fees and payouts</h2>
            <ul>
              <li>You set the price of each licence. FeatureMe keeps 15% of it and you get 85%.</li>
              <li>Buyers also pay a service fee on top. It goes towards card processing, and FeatureMe keeps any difference. It doesn&apos;t come out of your share.</li>
              <li>FeatureMe holds your money from each sale for at least 7 days, then sends it to your Stripe account, which pays it out to your bank. We hold it longer while the buyer&apos;s payment is disputed, and Stripe may hold it longer too.</li>
              <li>Buyers can also buy leases in the FeatureMe iPhone app, through Apple. You get the same share as on the website; any higher price in the app covers Apple&apos;s commission. Apple pays FeatureMe about a month after a sale, so your money from an in-app sale is sent 45 days after it. Exclusives are only sold on the website.</li>
              <li>You&apos;re responsible for your own income tax. Stripe or FeatureMe may have to report what you earn to the tax authorities and send you a tax form.</li>
              <li>If we change our percentage, the new one only applies to later sales.</li>
            </ul>
          </section>

          <section>
            <h2>7. Refunds and chargebacks</h2>
            <ul>
              <li>We may refund a buyer under the <a href="/buyer-terms#refunds">refund policy</a>, for example if a file is broken, isn&apos;t what your post described, or wasn&apos;t yours to sell.</li>
              <li>When a sale is refunded, you don&apos;t get your share of it, and if it was already sent to you it&apos;s taken back. The buyer&apos;s licence ends. If it was an exclusive, your post goes back on sale.</li>
              <li>If a buyer disputes a payment with their bank and wins, your share of it can be taken back too.</li>
              <li>Apple decides refunds for purchases made in the iPhone app. If Apple refunds one, your share of it is taken back the same way.</li>
              <li>If your Stripe balance doesn&apos;t cover what you owe back, it can come out of your later sales, or we may ask you to repay it.</li>
            </ul>
          </section>

          <section>
            <h2>8. If you break these terms</h2>
            <p>
              We can take posts off sale, refund buyers, pause or remove your ability to sell, or close your account. If someone makes a claim against FeatureMe because something you sold wasn&apos;t yours to sell, or because you broke these terms, you agree to cover the reasonable costs of that claim.
            </p>
          </section>

          <section>
            <h2>9. Copyright complaints</h2>
            <p>
              If you think something on sale here uses your music without permission, email us with a link to the post, what it copies and how to reach you. We review complaints and take down posts that infringe. The seller can reply if they think it&apos;s a mistake.
            </p>
          </section>

          <section>
            <h2>10. Stopping, and changes to these terms</h2>
            <p>
              You can take your posts off sale at any time on the Selling page. Licences you&apos;ve sold carry on. If we change these terms, you&apos;ll be asked to agree to the new version before you put anything else on sale. Each sale is covered by the version you had agreed to when it was made.
            </p>
          </section>

          <section>
            <h2>11. Contact</h2>
            <p><strong>Email:</strong> therealfeatureme@gmail.com</p>
          </section>
        </article>
      </main>
      <Footer />
    </div>
  );
}

export default SellerTermsPage;
