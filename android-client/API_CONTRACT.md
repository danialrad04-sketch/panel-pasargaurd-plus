# PasarGuard Plus billing API

The implementation is the FastAPI service in [billing-service](../billing-service/main.py). Android uses [BillingBackendContract.kt](app/src/main/java/com/pasarguard/vpn/data/api/BillingBackendContract.kt) for orders and [CustomerApi.kt](app/src/main/java/com/pasarguard/vpn/data/api/CustomerApi.kt) for its account. Send requests to the configured billing HTTPS origin. Monetary amounts are integer toman. Order timestamps ending in `_ms` are UTC epoch milliseconds.

## Customer access

- An installed customer's subscription uses `X-Subscription-Token`. New guests use a random 64-character hexadecimal `X-Purchase-Token`.
- A native account uses the opaque bearer session returned by the customer service. For renewal from that account include the selected subscription token when listing plans or placing the order.
- For native account requests use `X-Pasarguard-Client: native`. API failures normally contain FastAPI's `detail` property. Validation errors can contain a list instead of a string.

## Orders

| Method and path | Behavior |
|---|---|
| `GET /v1/billing/plans` | Destination card, payment window in minutes, visible plans in sales order and optional `storefront` display settings. |
| `POST /v1/billing/orders` | Create an order with JSON `plan_id` and `payment_method`. Send a UUID `Idempotency-Key` and reuse it for retries of the same checkout. Supports `CARD_TO_CARD` and `WALLET`. Wallet requires an account. Send `expected_price_toman` from the reviewed summary and echo the plan’s optional `offer_revision` as `expected_offer_revision`. The updated service returns `409 PRICE_CHANGED` or `409 OFFER_CHANGED` before reserving an amount or debiting the wallet if the reviewed offer changed. Discount codes are currently unavailable. |
| `GET /v1/billing/orders` | Orders visible to the caller. |
| `GET /v1/billing/orders/{id}` | Current payment and activation states for an owned order. |
| `POST /v1/billing/orders/{id}/receipt` | Multipart fields `tracking_number`, `payer_card_last4` and optional `receipt_image`. Provide a tracking number or image. Image limit is 512 KiB. Bank confirmation may arrive independently of this upload. |
| `GET /v1/billing/orders/{id}/subscription` | Subscription URL for an owned, fulfilled new purchase. |
| `POST /v1/billing/orders/{id}/transfer-ticket` | Obtain a one-time ticket for moving an eligible guest order into the signed-in account. |
| `POST /v1/customer/claim` | Claim the order using that ticket. |

The card payment window is 30 minutes. Payment states are `AWAITING_RECEIPT`, `PENDING_REVIEW`, `APPROVED`, `REJECTED` and `EXPIRED`. `APPROVED` can precede fulfillment. For orders with fulfillment, `activation_status` is `PENDING` or `READY`. The optional timeline fields are `submitted_at_ms`, `reviewed_at_ms` and `activation_ready_at_ms`. Historical orders can lack timeline dates. Receipts are append-only for card orders. Missing evidence can be supplied after bank approval. Expired unpaid orders and rejected orders return 409. An exact retry is safe. Changing existing evidence returns `RECEIPT_CONFLICT` and reusing a matching normalized image on a different order returns `RECEIPT_ALREADY_USED`.

After an ambiguous upload, Android reads the same order under the same identity. For new uploads the owner receives `receipt_upload_sha256`, the hexadecimal SHA-256 of the uploaded bytes before image processing. A missing or mismatched digest cannot confirm an image. Android retains unresolved checkout keys in encrypted storage for 30 minutes. A manual rejection can include `rejection_reason_fa`. A reconciled order reports the actual recorded amount as `final_price_toman`.

## TetraPay hosted checkout

The catalog may advertise `ONLINE_GATEWAY` in `payment_methods`. A catalog without that field continues to offer the legacy card flow. Create an owned order with the existing idempotency key and `payment_method: ONLINE_GATEWAY`, then use these endpoints with the same billing identity.

| Method and path | Behavior |
|---|---|
| `POST /v1/billing/orders/{id}/gateway` | Start or retrieve the same hosted payment for this order. The response includes `payment_url` for opening in an external browser. |
| `POST /v1/billing/orders/{id}/gateway/verify` | Verify on the backend and return the current order, including its fulfillment status. |

The browser may reopen the app via a payment return link. The app reloads the order from the server with its existing billing credentials. The server verifies payment against TetraPay and performs the existing fulfillment flow. The configured website and webhook secret belong to the billing server. `gateway_sandbox` denotes a simulated order.

## Android storefront

The authenticated catalog may include bilingual `title_*`, `subtitle_*`, `banner_title_*` and `banner_body_*`, an optional `featured_plan_id`, `layout` (`LIST` or `GRID`), `show_unit_prices`, `show_compare` and an ordered `faq` list. Language suffixes are `fa` and `en`. FAQ entries have bilingual `question_*` and `answer_*` fields. Missing storefront settings use the app defaults. The underlying `plans` array is authoritative for availability, amounts and renewals.

## Accounts and refunds

Native account paths are `POST /v1/customer/code`, `POST /v1/customer/verify`, `POST /v1/customer/login`, `GET /v1/customer/me` and `POST /v1/customer/logout`.

- `GET /v1/customer/wallet` returns `balance_toman` and refund entries. A refund amount becomes visible when the refund finishes.
- `GET /v1/customer/orders/{id}/cancel-preview` returns `quote`, `amount` and `balance`. The signed quote is valid for two minutes.
- `POST /v1/customer/orders/{id}/cancel` accepts JSON `{"quote":"…"}` and returns 202 when cancellation is recorded. A changed or expired quote returns 409 and the client fetches a new quote. Legacy account clients can submit without a quote. The wallet credit is recorded after successful access revocation.

## Management and distribution

The admin API under `/admin/api` uses the manager session and requires the configured origin for mutations. The order detail endpoint returns decisions and provisioning information. The `expedite` endpoint accepts a form field `reason` and advances existing queued work; the `deposits/{id}/match` endpoint takes JSON `order_id` and `reason` and atomically assigns the bank deposit and approves the order. Receipt images are available in the authenticated admin session. The dashboard sends the order’s `receipt_revision` as `revision` on image requests and as `receipt_revision` on review submissions. On `409 RECEIPT_CHANGED`, reload the evidence before deciding.

`GET /v1/app/config` accepts `platform`, `package_name`, `version_code` and optionally `abi`. A newer compatible update returns its version, download URL, SHA-256 checksum and optional `size_bytes`. The app requests the remaining bytes using HTTP Range and rechecks the full APK before installation. A missing or unavailable update returns 204. `GET /download/android.apk` is the public link to the currently offered Android APK and optionally accepts `abi`; it defaults to ARM64.

### Payment verification progress

Order responses may include `verification_state`. Pending orders can indicate
`BANK_WAIT`, `GATEWAY_WAIT`, `GATEWAY_RETRY`, or `REVIEW`. Approved orders may
identify `BANK_CONFIRMED`, `GATEWAY_CONFIRMED`, or `ADMIN_CONFIRMED`. The client
uses these hints for display only. Approval and provisioning remain server decisions.
After a browser return, older servers without these hints receive at most two
additional verification requests during checkout polling. Sandbox orders never
grant service.
