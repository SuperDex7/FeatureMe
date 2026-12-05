import Header from "../Components/Header";
import Footer from "../Components/Footer";
import '../Styling/PrivacyPage.css';

// Change this whenever the policy text changes
const LAST_UPDATED = "December 2, 2026";

function PrivacyPage() {
  return (
    <div className="fm-page">
      <Header />
      <main className="fm-page__main">
        <article className="fm-legal">
          <h1>Privacy Policy</h1>
          <p className="fm-legal__updated">Last updated: {LAST_UPDATED}</p>
          
          <section>
            <h2>1. Introduction</h2>
            <p>
              Welcome to FeatureMe ("we," "our," or "us"). We are committed to protecting your privacy and ensuring the security of your personal information. This Privacy Policy explains how we collect, use, disclose, and safeguard your information when you use our platform and services.
            </p>
          </section>

          <section>
            <h2>2. Information We Collect</h2>
            
            <h3>2.1 Information You Provide to Us</h3>
            <ul>
              <li><strong>Account Information:</strong> When you create an account, we collect your username, email address, and password (which is encrypted and securely stored).</li>
              <li><strong>Profile Information:</strong> You may choose to provide additional information such as profile pictures, banner images, bio, about section, location (optional), and social media links (optional).</li>
              <li><strong>Content:</strong> We collect content you post, including music files, audio files, images, descriptions, titles, genres, features, pricing information, and comments you make on posts.</li>
              <li><strong>Subscriptions:</strong> If you subscribe to FeatureMe Plus, you pay through Stripe on the web or through Apple in the iPhone app. We store your Stripe customer and subscription IDs or your App Store subscription ID, and your subscription status. We never see or store your card details.</li>
              <li><strong>Buying licences:</strong> When you buy a licence, Stripe collects your card details, email address and the name on your payment. We store a record of the purchase: the post, the licence, the price, the time, your username and the name from your payment, and which version of the buyer terms applied. We don&apos;t see or store your card details.</li>
              <li><strong>Selling and payouts:</strong> To sell, or to get a share of sales as a featured artist, you set up payouts with Stripe. Stripe collects your identity details (such as your name, date of birth and the last digits of your Social Security number), your address and your bank account, and verifies them. We don&apos;t see those details. We store your Stripe account ID, whether Stripe can pay you, when you agreed to the seller terms, and a record of each sale and what each person earned from it.</li>
              <li><strong>Reports:</strong> If you report a purchase, we store your report (the reason and anything you write) along with the purchase it&apos;s about.</li>
              <li><strong>Communication:</strong> We collect information you provide when you communicate with other users through our messaging features.</li>
            </ul>

            <h3>2.2 Information We Collect Automatically</h3>
            <ul>
              <li><strong>Engagement Data:</strong> We track when you view, like, download, or comment on posts. This includes storing your username, the post ID, timestamps of first and last view, and view counts.</li>
              <li><strong>Account Activity:</strong> We store lists of posts you've created, posts you've liked, chats you're part of, badges you've earned, and demos you've uploaded.</li>
              <li><strong>Account Metadata:</strong> We automatically record when your account was created.</li>
              <li><strong>Authentication:</strong> We use cookies to store your authentication token (JWT) to keep you logged in.</li>
              <li><strong>IP Address:</strong> We use your IP address to limit how many requests can be made in a short time, which protects the platform from abuse. These counts are kept for up to an hour. Our servers may also record IP addresses in their logs.</li>
            </ul>

            <h3>2.3 Information We Do NOT Collect</h3>
            <ul>
              <li>We do not use third-party analytics services (such as Google Analytics).</li>
              <li>We do not collect device identifiers, browser fingerprinting, or detailed device information.</li>
              <li>We do not track your activity across other websites.</li>
              <li>We do not collect location data from your device (only the location you optionally provide in your profile).</li>
            </ul>
          </section>

          <section>
            <h2>3. How We Use Your Information</h2>
            <p>We use the information we collect for various purposes, including:</p>
            <ul>
              <li>To provide, maintain, and improve our services</li>
              <li>To create and manage your account</li>
              <li>To process purchases, deliver the files and licences you buy, and send related notifications</li>
              <li>To pay creators and featured artists their share of each sale, and to handle refunds, payment disputes and reports</li>
              <li>To keep records of sales for tax and legal purposes (Stripe may report creators&apos; earnings to tax authorities)</li>
              <li>To communicate with you about your account, our services, and updates</li>
              <li>To track post views, likes, downloads, and comments for analytics purposes (available to post creators with premium subscriptions)</li>
              <li>To provide personalized features such as showing posts you've liked and users you follow</li>
              <li>To detect, prevent, and address technical issues and security threats</li>
              <li>To review reports. When you report a post, comment, profile or message, we keep a copy of it. For a message, that copy includes the five messages before it in the same conversation, so our team can understand what happened. Otherwise we don&apos;t read your private messages. The person you report isn&apos;t told who reported them.</li>
              <li>To enforce our <a href="/terms">terms of service</a>, <a href="/seller-terms">seller terms</a> and <a href="/buyer-terms">buyer terms</a>, and protect our rights</li>
              <li>To comply with legal obligations</li>
            </ul>
          </section>

          <section>
            <h2>4. How We Share Your Information</h2>
            <p>We do not sell your personal information. We may share your information in the following circumstances:</p>
            <ul>
              <li><strong>Public Profile Information:</strong> Your username, profile picture, banner, bio, and public posts are visible to other users on our platform.</li>
              <li><strong>Between buyers and sellers:</strong> When you buy a licence, the post&apos;s creator and any featured artists with a share of its sales see your username and what you bought. Your licence PDF names you (using the name from your payment) and the creator. Featured artists see their own share of a post&apos;s sales, not anyone else&apos;s.</li>
              <li><strong>Service Providers:</strong> We may share information with third-party service providers who perform services on our behalf:
                <ul>
                  <li><strong>Stripe:</strong> For payments, subscriptions, refunds and disputes, and for creators&apos; payout accounts (identity checks, payouts and tax forms). Stripe handles this information under its own <a href="https://stripe.com/privacy" target="_blank" rel="noopener noreferrer">privacy policy</a>.</li>
                  <li><strong>Apple:</strong> For FeatureMe Plus subscriptions bought in the iPhone app.</li>
                  <li><strong>Amazon Web Services:</strong> Our servers, and storage for uploaded files such as music, images and files sold on FeatureMe.</li>
                  <li><strong>MongoDB:</strong> Our database hosting provider where your data is stored.</li>
                  <li><strong>Resend:</strong> For sending verification codes, password resets and purchase reports.</li>
                </ul>
              </li>
              <li><strong>Legal Requirements:</strong> We may disclose information if required by law, court order, or government regulation, or if we believe disclosure is necessary to protect our rights, property, or safety, or that of others.</li>
              <li><strong>Business Transfers:</strong> In the event of a merger, acquisition, or sale of assets, your information may be transferred as part of that transaction.</li>
              <li><strong>With Your Consent:</strong> We may share your information with your explicit consent or at your direction.</li>
            </ul>
          </section>

          <section>
            <h2>5. Data Security</h2>
            <p>
              We implement appropriate technical and organizational security measures to protect your personal information against unauthorized access, alteration, disclosure, or destruction. However, no method of transmission over the internet or electronic storage is 100% secure, and we cannot guarantee absolute security.
            </p>
          </section>

          <section>
            <h2>6. Your Rights and Choices</h2>
            <p>Depending on your location, you may have certain rights regarding your personal information, including:</p>
            <ul>
              <li><strong>Access:</strong> You can access and update your account information through your profile settings.</li>
              <li><strong>Deletion:</strong> You can delete your account in your profile settings, or ask us to. See &ldquo;How Long We Keep Your Information&rdquo; for what stays afterwards.</li>
              <li><strong>Correction:</strong> You can update or correct your personal information at any time through your account settings.</li>
              <li><strong>Opt-Out:</strong> You can opt out of certain communications by adjusting your notification preferences or unsubscribing from marketing emails.</li>
              <li><strong>Data Portability:</strong> You may request a copy of your data in a portable format.</li>
            </ul>
          </section>

          <section>
            <h2>7. How Long We Keep Your Information</h2>
            <p>
              We keep your information while your account is open. When you delete your account, we delete your profile, your posts and demos (with their files), your likes, follows and notifications, and remove you from chats. Some information stays:
            </p>
            <ul>
              <li>Records of purchases and sales, reports, and agreements to the seller terms, because we need them for tax, accounting, refunds, disputes and legal claims. Buyers keep access to licences they bought, and the files those licences include.</li>
              <li>Messages you sent and comments you left on other people&apos;s posts may stay visible to others.</li>
              <li>Stripe and Apple keep their own records under their own policies.</li>
            </ul>
          </section>

          <section>
            <h2>8. Cookies and Local Storage</h2>
            <p>
              We use the following storage technologies:
            </p>
            <ul>
              <li><strong>Cookies:</strong> We use cookies to store your authentication token (JWT) to keep you logged in. This cookie is essential for the platform to function. You can delete cookies through your browser settings, but this will log you out of the platform.</li>
              <li><strong>Local Storage:</strong> We use browser local storage to temporarily store view tracking cooldown timestamps. This prevents spam viewing and helps us provide accurate view counts. This data is stored locally on your device and is not transmitted to our servers.</li>
            </ul>
            <p>
              We do not use third-party tracking cookies or advertising cookies. You can instruct your browser to refuse all cookies or to indicate when a cookie is being sent. However, if you do not accept cookies, you will not be able to stay logged in to our platform.
            </p>
          </section>

          <section>
            <h2>9. Children's Privacy</h2>
            <p>
              Our platform is not intended for children under the age of 13. We do not knowingly collect personal information from children under 13. If you believe we have collected information from a child under 13, please contact us immediately, and we will take steps to delete such information. You must be at least 18 to sell on FeatureMe or receive a share of sales.
            </p>
          </section>

          <section>
            <h2>10. Third-Party Content and Links</h2>
            <p>
              Our platform contains third-party content and links in the following ways:
            </p>
            <ul>
              <li><strong>User-Generated Content:</strong> All posts, music, images, comments, and messages on our platform are created and uploaded by users. We do not create or control this content, but we provide the platform for users to share it.</li>
              <li><strong>External Links:</strong> Users may include links to their social media profiles (YouTube, Spotify, SoundCloud, Instagram, TikTok, etc.) in their profiles. These links are user-provided and we do not control the content on those external sites.</li>
              <li><strong>External Services:</strong> We send you to third-party services such as Stripe for checkout and payout setup, and link to our own social media profiles.</li>
            </ul>
            <p>
              We are not responsible for the privacy practices, content, or availability of third-party websites or services. We encourage you to review the privacy policies and terms of service of any third-party sites you visit.
            </p>
          </section>

          <section>
            <h2>11. International Data Transfers</h2>
            <p>
              Your information may be transferred to and processed in countries other than your country of residence. These countries may have data protection laws that differ from those in your country. By using our services, you consent to the transfer of your information to these countries.
            </p>
          </section>

          <section>
            <h2>12. Changes to This Privacy Policy</h2>
            <p>
              We may update this Privacy Policy from time to time. We will notify you of any changes by posting the new Privacy Policy on this page and updating the "Last Updated" date. You are advised to review this Privacy Policy periodically for any changes.
            </p>
          </section>

          <section>
            <h2>13. Contact Us</h2>
            <p>
              If you have any questions about this Privacy Policy or our privacy practices, please contact us at:
            </p>
            <p>
              <strong>Email:</strong> therealfeatureme@gmail.com<br />
              <strong>Website:</strong> <a href="https://featureme.co">https://featureme.co</a>
            </p>
          </section>
        </article>
      </main>
      <Footer />
    </div>
  );
}

export default PrivacyPage;

