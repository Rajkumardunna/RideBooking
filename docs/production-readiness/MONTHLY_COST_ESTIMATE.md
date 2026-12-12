# RideBokking – Monthly and One-Time Cost Estimate (Hyderabad pilot)

Checked: 13-Dec-2026. **Planning estimate, not a quote.** Nothing has been bought.

## 1. Basis

| Item | Value used | Status |
|---|---|---|
| Exchange rate | **₹96 per US$** | Assumption. 2026 sources show roughly ₹94–96 ([BankBazaar](https://www.bankbazaar.com/currency-exchange/usd-to-inr.html), [Wise](https://wise.com/in/currency-converter/usd-to-inr-rate)). Every ₹1 change moves the AWS total by about 1 % |
| GST on AWS | **18 %** (IGST, or CGST 9 % + SGST 9 % in Delhi) charged by AWS India; claimable as input credit with a GSTIN | Verified: [AWS India tax help](https://aws.amazon.com/tax-help/india/) |
| Lightsail Linux bundles (with IPv4) | 2 GB **$12**, 4 GB **$24**, 8 GB **$44** per month; Mumbai includes **half** the transfer allowance of other regions | Third-party, **to verify** on [aws.amazon.com/lightsail/pricing](https://aws.amazon.com/lightsail/pricing): [cloudburn](https://cloudburn.io/blog/amazon-lightsail-pricing), [stackrates](https://stackrates.ai/hosting/aws-lightsail/), [itforsme](https://www.itforsme.in/pricing/aws-lightsail-india) |
| Lightsail transfer overage (Mumbai) | about $0.13 per GB | Third-party, to verify |
| Lightsail managed DB | entry bundle **$15** (verified on the pricing page); Standard 2 GB assumed **$30**; High-availability ≈ 2× standard | $30 and 2× **to verify**: [AWS Jan-2026 announcement](https://aws.amazon.com/about-aws/whats-new/2026/01/larger-managed-database-bundles-lightsail), [cloudburn](https://cloudburn.io/blog/amazon-lightsail-pricing) |
| Lightsail object storage | $1 (5 GB), $3 (100 GB), $5 (250 GB) per month | Verified: [Lightsail buckets FAQ](https://docs.aws.amazon.com/lightsail/latest/userguide/amazon-lightsail-faq-buckets.html) |
| Lightsail snapshots | $0.05 per GB-month, incremental | Verified: [Lightsail snapshots FAQ](https://docs.aws.amazon.com/en_us/lightsail/latest/userguide/amazon-lightsail-faq-snapshots.html) |
| Lightsail DNS | 3 M queries/month included, then $0.40 per million | Verified (same FAQ family) |
| EC2 Mumbai | t4g.medium **$0.0224/h** (~$16.4/month), t4g.large **$0.0448/h** (~$32.7) | Third-party, consistent across sources: [trucost](https://trucost.cloud/instances/ec2/ap-south-1/t4g.medium), [Spare Cores](https://sparecores.com/server/aws/t4g.medium) |
| RDS PostgreSQL Mumbai | not found in search | **To verify** on the RDS pricing page |
| Cloud Run / Cloud SQL | US-tier rates ~$0.000024 per vCPU-s (request billing); Cloud SQL db-g1-small ~$26–36/month; Mumbai typically higher | Third-party, **to verify**: [dev.to](https://dev.to/abhijais1/google-cloud-run-pricing-explained-request-vs-instance-billing-in-2026-2jpe), [Bytebase](https://www.bytebase.com/dbcost/cloudsql-pricing/) |

## 2. Recommended configuration (Option A) – monthly

| # | Item | US$ | ₹ (×96) |
|---|---|---|---|
| 1 | PROD app server: Lightsail 4 GB, 2 vCPU, 80 GB SSD | 24.00 | 2,304 |
| 2 | PROD database: Lightsail managed PostgreSQL Standard 2 GB (auto backups included) | 30.00 | 2,880 |
| 3 | PROD object storage bucket 100 GB (dumps + document copies) | 3.00 | 288 |
| 4 | PROD daily instance snapshots (≈ 30 GB stored incl. increments – assumption) | 1.50 | 144 |
| 5 | Static IP (attached), DNS zone, Let's Encrypt, Lightsail metric alarms | 0.00 | 0 |
| | **PROD AWS subtotal** | **58.50** | **5,616** |
| 6 | UAT server: Lightsail 2 GB with PostgreSQL on the same host (UAT only) | 12.00 | 1,152 |
| 7 | UAT snapshots (2 kept) | 0.50 | 48 |
| | **AWS subtotal** | **71.00** | **6,816** |
| 8 | GST 18 % on AWS | | 1,227 |
| | **AWS total incl. GST** | | **8,043** |
| 9 | Transactional SMS OTP: 4,000 SMS × ₹0.20 all-in (assumption; market ₹0.13–0.25) | | 800 |
| 10 | GST 18 % on SMS | | 144 |
| 11 | Email (Amazon SES, low volume) – assumption ≤ 3,000 emails | | 50 |
| 12 | Domain `.in`, ~₹1,000/year spread monthly | | 85 |
| 13 | Maps/geocoding: provider free tier during pilot (Google per-SKU free caps or Ola Maps free tier – terms to verify) | | 0 |
| 14 | Push notifications (Firebase Cloud Messaging) | | 0 |
| 15 | Contingency (map overage, transfer, extra SMS) | | 1,000 |
| | **Total monthly estimate** | | **≈ ₹10,122** |
| | Budget ceiling | | 12,000 |
| | Headroom | | ≈ ₹1,878 |

**Not included (variable, paid from revenue):** payment gateway fees (~1.95–2 % + 18 % GST per online payment; see THIRD_PARTY_PROVIDER_COMPARISON.md),
Telangana gig-worker welfare fee if applicable (reported, to verify), staff costs, marketing, legal fees.

## 3. Alternatives – monthly, PROD only (same ₹96 and 18 % GST)

| Option | Components | US$ | ₹ incl. GST | Notes |
|---|---|---|---|---|
| A (recommended) | 4 GB app + managed DB 2 GB + bucket + snapshots | 58.50 | **6,627** | Managed backups/PITR, DB isolated |
| A-HA | as A with HA managed DB (≈ 2×) | 88.50 | 10,025 | Leaves too little for UAT/SMS within ₹12,000 |
| B-4 GB | Lightsail 4 GB, app + PostgreSQL on one host + bucket + snapshots | 29.00 | 3,285 | Tight memory, self-managed backups |
| B-8 GB | Lightsail 8 GB, app + PostgreSQL on one host + bucket + snapshots (~60 GB) | 50.00 | 5,664 | Cheapest robust single box; data shares failure domain |
| C | EC2 t4g.medium (~$16.4) + EBS gp3 40 GB (~$4, to verify) + public IPv4 (~$3.6) + RDS small instance (~$25–30, **to verify**) + RDS storage 20 GB (~$3) + transfer beyond free 100 GB | ≈ 52–57 | ≈ 5,900–6,500 | Pay-per-use transfer; better scaling path; more setup |
| C-8 GB | as C with t4g.large | ≈ 68–74 | ≈ 7,700–8,400 | |
| D | Cloud Run 1 vCPU / 2 GiB **always on** (min instances 1, instance billing, ≈ $50–60 at US rates) + Cloud SQL small (~$30–40) + storage | ≈ 85–105 | ≈ 9,600–11,900 | Mumbai rates likely higher; needs code change for documents; not recommended |

## 4. One-time setup costs (known items)

| Item | Estimate | Status |
|---|---|---|
| Domain `.in` first year | ₹600–1,100 | Sources: [Domain India](https://domainindia.com/support/kb/domain-registration-fees), [webhost365](https://webhost365.net/in/domains/) |
| DLT principal-entity registration | ≈ ₹5,900 (some operators waive) + possible template fees | Third-party, to verify with the chosen operator portal: [SignOps](https://signops.dev/blog/sms-otp-cost-india/), [Message Central](https://www.messagecentral.com/en-in/blog/a2p-sms-pricing-india) |
| Google Play Console developer account | US$25 one-time (≈ ₹2,400) | Widely published; **to verify** in Play Console at sign-up |
| D-U-N-S number (for a Play organisation account) | Usually free | To verify |
| Payment gateway onboarding | ₹0 setup at the main gateways | Third-party: [Unlimit](https://www.unlimit.com/blog/payments/best-payment-gateways-in-india-top-5-in-2026/) |
| TLS certificates | ₹0 (Let's Encrypt) | |
| SMS wallet first top-up | ₹1,000–2,000 (prepaid) | Assumption |
| Legal: privacy policy, terms, refund policy, driver/operator agreements | **Quote required** | Not estimated |
| Company, GST and bank setup (needed for KYC with gateway, DLT and Play organisation) | **Quote required** | Outside this plan |
| **Known total** | **≈ ₹10,000–11,500** + legal and company setup | |

## 5. Sensitivity

* Exchange rate ₹100/US$: AWS total incl. GST becomes ≈ ₹8,378 (+₹335).
* SMS 10,000 per month: +₹1,416 incl. GST → total ≈ ₹11,538 (still under ₹12,000).
* If the managed DB 2 GB bundle costs more than $30, use the 1 GB bundle ($15, verified) for the first months or Option B-8 GB.
