# 25 — Free app download page and Google Search

Goal: a person searches **RideBooking** on Google, opens the customer website and downloads the Android app.
Everything here is free (no Play Store fee, no paid hosting).

## What the website has

| Address | What it is |
|---|---|
| `/download` | "Download the RideBooking app" page: Download button, version, what's new, install steps. |
| Home page | "Get the Android app" card links to `/download`. |
| Footer and phone menu | "Download the app" / "Get the app" link. |
| `/robots.txt` | Lets Google read the public pages; hides private pages (trips, account, tickets `/t/`, `/b/`, trip share `/share/`). |
| `/sitemap.xml` | List of public pages for Google (home, download, bus, carpool, ride, register). Written only when the site address is known (below). |

The customer website no longer has `noindex`, so Google may list it. Admin and Operator websites still have `noindex` (staff only).

## 1. Put the APK link (every new APK)

1. Run the DEV build workflow, download the APK artifact.
2. Upload the `.apk` to Google Drive → Share → **Anyone with the link** → copy link.
   Better download link format: `https://drive.google.com/uc?export=download&id=FILE_ID`
   (FILE_ID is the long code in the share link between `/d/` and `/view`).
3. Admin website → System Configuration → **APP**: set `app.apk_url` (https link), `app.latest_version`,
   `app.latest_build` (= workflow run number), `app.release_notes` (one line per change, starting with `-`).
4. No redeploy needed. The `/download` page and the in-app update notice both use these settings.
   Without `app.apk_url` the page says "The download link is coming soon".

## 2. Site address for the sitemap (one time)

On Render → customer website (static site) → Environment, add
`RB_PUBLIC_CUSTOMER_WEB_URL` = the customer site's https address (for example `https://your-site.onrender.com`),
then redeploy the customer website. (If it is missing, the build tries Render's own `RENDER_EXTERNAL_URL`;
if neither is there, only robots.txt is written.)

Check: open `https://<customer site>/robots.txt` and `https://<customer site>/sitemap.xml`.

## 3. Google Search Console (free, one time)

1. Open https://search.google.com/search-console and sign in with your Google account.
2. **Add property** → choose **URL prefix** → paste the customer site address → Continue.
3. Verify: choose **HTML tag**, copy only the `content="..."` value. Send it to Claude to add as
   `<meta name="google-site-verification" ...>` in `customer-web/index.html`, push, redeploy, then press **Verify**.
   (A `*.onrender.com` address cannot use the Domain/DNS method; the HTML tag works.)
4. Left menu → **Sitemaps** → enter `sitemap.xml` → Submit.
5. Left menu → **URL inspection** → paste `https://<customer site>/download` → **Request indexing**. Do the same for the home page.

Google usually shows a new site in a few days to 2 weeks. Searching `site:<customer site address>` on Google shows what is listed.

## Tips

- A short custom domain (e.g. `ridebooking.in`, about ₹500–900 a year) ranks and looks better than `onrender.com`, but is optional.
- Share the `/download` link on WhatsApp, Facebook and YouTube; links from other sites help Google find it faster.
- Android shows "unknown source" warnings for APKs outside Play Store; the install steps on the page explain them.
  Play Store publishing (one-time Google fee) is parked for later.
