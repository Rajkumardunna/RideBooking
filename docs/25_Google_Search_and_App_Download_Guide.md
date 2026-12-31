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

## 1. The APK link (nothing to do per build)

Every **RideBooking DEV Build** run that builds the APK publishes it on GitHub Releases. This link never changes and always gives the newest APK:

`https://github.com/Rajkumardunna/RideBooking/releases/latest/download/RideBooking.apk`

- The backend reads `latest.json` from the same place every few minutes, so the in-app update notice and the `/download` page follow
  each new build by themselves. Settings in Admin website → System Configuration → **APP**: `app.release_feed.enabled`,
  `app.release_feed.url`, `app.release_feed.minutes`.
- The APK is published last, after the backend and websites of the same run are live.
- "What is new" text: fill `release_notes` when starting the workflow; when empty, `app.release_notes` from Admin is shown.
- Force update: `app.min_build` is still set by hand.
- To type the values by hand again: set `app.release_feed.enabled` to `false`, then `app.latest_version`, `app.latest_build`, `app.apk_url`,
  `app.apk_sha256` (the workflow summary shows them). A typed build number higher than the published one is always used.
- Works only while the GitHub repository is public. Do not mark any other release in this repository as "latest".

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
