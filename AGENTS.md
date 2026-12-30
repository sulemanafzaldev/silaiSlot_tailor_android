# SilaiSlot Android project

SilaiSlot helps a tailor keep customer measurements, accept work against available stitching time, promise realistic pickup dates, and track orders and payments offline. Preserve the shop owner's existing workflow. Use this guide for future screenshot tasks.

## Inspect the current Android project first

- The owner reports that shop setup, Home and the order journey through confirmation are already built. Verify the existing UI, navigation, calculations and persistence separately. A visible screen alone does not establish that its data is saved.
- Trace the actual click listener, route, ViewModel, repository and Room calls before editing. Reuse project names, resources, adapters, existing models and navigation. Preserve unrelated user edits and working screens.
- Use Kotlin, XML layouts, Material components, ViewBinding, MVVM, Room, coroutines and Flow. Follow the existing dependency injection, module structure and navigation conventions. Reuse Hilt where configured. Keep business rules outside Activities and Fragments. No Compose migration, new backend or mandatory login.
- If a screenshot conflicts with verified behavior, follow the user's explicit request, resolve minor visual choices from nearby screens and state important assumptions. Ask only when an unresolved choice changes saved data or business behavior.

## Entry and navigation

- First use collects shop details, working hours and service defaults. Completed setup routes to Home on later launches. Preserve the existing completion flag and Back behavior.
- Root destinations are Home, Orders, Customers, Calendar and More. Respect the project's actual entry points. The owner's order action opens Create Order. If the Orders tab already displays a list, preserve it and use its New Order action. Keep root navigation off full-screen editors and details unless the existing design requires otherwise.
- Use only the existing availability interaction for scheduling. Keep Calendar focused on delivery dates and orders. The owner removed separate daily workload and holiday/capacity screens.
- The following IDs are planning references. Map them to existing destinations. Do not create 30 new files or routes from this list.

| ID | Screen | Purpose |
| --- | --- | --- |
| 01 | Home | Show current orders, pickups, outstanding balances and quick actions. |
| 02 | Orders | Find and filter orders, then open an order or start a new one. |
| 03 | Customers | Find a customer or add a new one. |
| 04 | Calendar | Select a delivery date and open the associated orders. |
| 05 | More | Open payments, reports, templates, settings and backup. |
| 06 | Splash | Route according to saved setup state. |
| 07 | Welcome | Begin setup or enter the existing restore flow. |
| 08 | Language | Choose English or Urdu and preserve the choice. |
| 09 | Shop setup | Save business details, currency and measurement units. |
| 10 | Working hours | Maintain weekly opening hours, breaks and days off. |
| 11 | Garment defaults | Set usual minutes and prices for each service. |
| 12 | Setup success | Review shop details and go to Home. |
| 13 | Add customer | Save a new customer and optionally begin measurements. |
| 14 | Customer profile | Show measurements, orders, payments and balances. |
| 15 | Garment selection | Choose the appropriate measurement form. |
| 16 | Measurements | Enter garment-specific measurements, units and fit notes. |
| 17 | Measurement history | Compare or reuse dated versions. |
| 18 | Edit customer | Change or archive the customer's details without losing history. |
| 19 | Create or edit order | Build one draft with customer, items, requested date and price. |
| 20 | Check delivery availability | Show a fit, a conflict or the earliest feasible alternative. |
| 21 | Review and confirm | Review the proposed date and totals, then commit once. |
| 22 | Order details | Update progress, reschedule, collect or cancel the order. |
| 23 | Record payment | Add a manual payment and preview the remaining amount. |
| 24 | Pending payments | Find unpaid balances, including delivered orders. |
| 25 | Payment history | Inspect recorded transactions by customer and order. |
| 26 | Digital receipt | Preview, save or manually share an order receipt. |
| 27 | Business reports | Summarize orders, collections and outstanding amounts. |
| 28 | Templates | Edit future garment and measurement defaults. |
| 29 | Settings | Edit shop and app preferences through reusable forms. |
| 30 | Backup and restore | Export local data or validate a backup before restoring. |

## The order flow is the primary reference

1. **New Order → Create Order (19).** Collect the customer or permitted paper slip, garments, quantities, estimated minutes, selected measurements, prices, discount, advance, method, requested pickup and notes supported by the current form. Preserve draft identity through Back, rotation and ordinary navigation. Editing an existing order keeps its ID.
2. **Check Delivery Availability → Check Availability (20).** Validate the form. Pass the same draft. Show required work, committed work, available time and any shortage. No booking, payment or capacity reservation happens here.
3. **Date available.** Continue to Review & Confirm Order with the requested date. **Date unavailable.** Show the earliest later feasible date. Accept Recommended Date updates the draft's proposed date and opens Review & Confirm Order directly. Choose Another Date reruns the calculation. Preserve the original request for comparison. Never silently change a confirmed promise.
4. **Review & Confirm Order (21).** Show the same customer, items, measurements, date, work estimate, total, advance and balance. Back or Edit restores the populated draft. Recheck availability after relevant edits. A review is still a draft.
5. **Confirm & Save Order.** Re-read current availability at the point of saving. In one Room transaction, validate against current bookings, save the order, its items and measurement references or snapshots, and record a positive advance once. Use a stable identity and guard retries and double taps. A new order starts Pending. An edit updates the existing record and preserves payments. If availability changed or saving fails, keep the draft, display the reason and offer recovery. Never show a false success.
6. **After successful commit.** Clear the completed draft, prevent Back from submitting it again, and use the existing success feedback. Support View Order Details, Generate Receipt and Go to Dashboard where present. Home, Orders, Calendar and the customer's profile should update from Room-backed state.

## Calculation and integrity rules

- Use integer minutes. Total work is the sum of quantity times minutes per item. Prices and discounts use exact currency amounts. Total equals the item subtotal minus discount. Before save, preview total minus the proposed advance. After save, subtract all recorded payments, including that advance exactly once. Reject invalid quantities, negative or excessive discounts, overpayments and zero-value payment transactions.
- Use the shop's local date. Net usable minutes account for working days, closing time, breaks and configured exceptions. For today use only actual time left. Exclude time already worked and avoid deducting breaks twice. A closed day cannot be offered as a new pickup date.
- For one maker with work that can be split across days, compare cumulative usable minutes through each deadline with unfinished minutes due by then. Include the proposed work from its candidate deadline onward. Check later commitments as well. Exclude the old version when editing. If existing work is already overdue or overloaded, ask for a queue review. Never suggest a date beyond the configured search horizon. Show a no-fit state if needed.
- Pending → Cutting → Stitching → Ready → Delivered. Cancelled releases remaining capacity. Only unfinished minutes consume capacity. Payment status is independent. A delivered order can still have money due. Preserve order, measurement and payment history.
- Use Room as the source of truth. Reuse existing schema and relationship patterns, observe updates with lifecycle-aware collection, and test any needed migration without destructive data loss. Keep personal data out of logs. Do not expose measurements on receipts.
- Cash, JazzCash, Easypaisa and bank transfer are manual records. Never request payment credentials. Keep optional cloud backup separate from routine offline work. Do not add backup integrations, extra screens or unrelated features unless requested.

## Acceptance examples for order changes

Use synthetic records in tests only. These examples assume two full open days with no other work.

- Two Shalwar Kameez at PKR 1,500 and 180 minutes each give PKR 3,000 and 360 minutes. A PKR 200 discount gives PKR 2,800. A PKR 1,000 advance leaves PKR 1,800. A later PKR 800 payment leaves PKR 1,000.
- Day one offers 480 minutes and has 300 committed. The 360-minute order is 180 minutes short. Day two brings cumulative time to 960 minutes and existing commitments to 540. The proposed job fits with 60 minutes to spare.
- In a separate case, 300 minutes are due on day one and another 600 on day two. With 480 usable minutes each day, adding 120 minutes due on day one fits that day but makes day two 60 minutes short. Reject that proposal.
- Verify both date paths, Back and Edit, no writes before confirmation, stale review, double tap, failed transaction and restart. Confirm only one order and one advance exist and dependent screens reflect the correct totals.

## When the owner sends a screenshot

1. Identify the screen, its entry point, source data, actions, Back behavior and destination. A screenshot of an existing screen updates that screen in place. A screenshot request covers only the requested flow.
2. Match the visual hierarchy, spacing, typography, icons, controls and states with reusable XML resources. Support small screens, keyboard insets, accessible actions and existing English/Urdu RTL conventions. Treat sample values as illustrative.
3. Implement the requested UI and behavior in the existing architecture. Connect real data, validation, actions, loading, empty, error and success states as applicable. Do not persist screenshot examples as production records.
4. Run relevant existing Gradle build, test and lint tasks available in the project. Inspect the UI on a device or emulator if available. Report actual results and any unverified parts. Never claim a device test or working flow from static inspection alone.
5. Summarize the changed files, navigation path, data effects and a short manual test in simple Roman Urdu unless the owner requests another language.
