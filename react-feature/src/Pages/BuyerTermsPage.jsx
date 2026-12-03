import Header from "../Components/Header";
import Footer from "../Components/Footer";
import { BUYER_TERMS_VERSION, termsDate } from "../constants/saleTerms";
import "../Styling/PrivacyPage.css";

// Change BUYER_TERMS_VERSION (here and on the server) whenever this text changes.
// Stripe's checkout links here (PAID_DOWNLOADS.md), so it has to stay public.
function BuyerTermsPage() {
  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <article className="fm-legal">
          <h1>Buyer terms and refund policy</h1>
          <p className="fm-legal__updated">Last updated: {termsDate(BUYER_TERMS_VERSION)}</p>

          <section>
            <h2>1. What you&apos;re buying</h2>
            <ul>
              <li>You&apos;re buying a licence to use a piece of music, and the files that come with it. You aren&apos;t buying the music itself or its copyright.</li>
              <li>The licence is an agreement between you and the creator who sold it. FeatureMe (&quot;we,&quot; &quot;our,&quot; or &quot;us&quot;) runs the marketplace and the payment, but isn&apos;t a party to the licence.</li>
              <li>What you can do depends on the licence you pick. The terms are listed on the post before you buy, and you get them as a PDF afterwards. If this page and your licence PDF differ, the PDF decides how you can use the music.</li>
            </ul>
          </section>

          <section>
            <h2>2. Non-exclusive and exclusive licences</h2>
            <ul>
              <li><strong>Leases (Basic, Premium and Stems)</strong> are non-exclusive. The creator can license the same music to other people, and can sell exclusive rights later. Your lease stays valid if they do. The post shows how many licences have been sold.</li>
              <li><strong>Exclusive rights</strong> take the music off sale, so nobody else can license it from then on. If another payment comes in just after yours, that buyer is refunded. Leases sold before yours stay valid.</li>
            </ul>
          </section>

          <section>
            <h2>3. Paying</h2>
            <ul>
              <li>You must be at least 18, or have permission from a parent or guardian.</li>
              <li>You pay the licence price plus a service fee, both shown before you pay. The service fee goes towards card processing, and FeatureMe keeps any difference. Stripe takes the payment and we never see your card number.</li>
              <li>Your licence starts when the payment goes through, and you can download your files straight away from Purchases. Keep your own copy of them and of your licence PDF.</li>
            </ul>
          </section>

          <section id="refunds">
            <h2>4. Refunds</h2>
            <p>
              Files are delivered right away, so sales are final unless something is wrong with what you got. We don&apos;t refund because you changed your mind, picked the wrong licence or didn&apos;t use the music.
            </p>
            <p>We&apos;ll refund you in full, including the service fee, if:</p>
            <ul>
              <li>a file is missing, empty, broken or won&apos;t open;</li>
              <li>what you got isn&apos;t what the post described, such as a different song or a much lower quality than advertised;</li>
              <li>the creator didn&apos;t have the right to sell it to you;</li>
              <li>you were charged twice for the same licence; or</li>
              <li>your payment went through just after someone else bought the exclusive rights.</li>
            </ul>
            <h3>How to ask</h3>
            <p>
              Go to Purchases and choose <strong>Not what was advertised?</strong> within 7 days of buying. If you were sold something the creator didn&apos;t have the right to sell, you can tell us at any time. You can also email us. We&apos;ll look at the files and the post, and may ask you or the creator for more details.
            </p>
            <h3>After a refund</h3>
            <ul>
              <li>The money goes back to the card or account you paid with. Your bank may take several days to show it.</li>
              <li>Your licence ends. You must stop using the music, delete the files, and take down anything you released with it.</li>
            </ul>
            <h3>Bought in the iPhone app?</h3>
            <p>
              Licences bought in the FeatureMe iPhone app are paid to Apple, so Apple handles their refunds: ask at reportaproblem.apple.com. You can still report a problem with the files to us from Purchases, so we can deal with the creator.
            </p>
            <p>Nothing here takes away refund rights you have by law.</p>
          </section>

          <section>
            <h2>5. Payment disputes</h2>
            <p>
              Please ask us for a refund before disputing a payment with your bank. While a dispute is open, your downloads and licence are paused. If the payment is reversed, your licence ends.
            </p>
          </section>

          <section>
            <h2>6. Changes to these terms</h2>
            <p>We may update this page. Each purchase is covered by the version that was here when you bought it.</p>
          </section>

          <section>
            <h2>7. Contact</h2>
            <p><strong>Email:</strong> therealfeatureme@gmail.com</p>
          </section>
        </article>
      </main>
      <Footer />
    </div>
  );
}

export default BuyerTermsPage;
