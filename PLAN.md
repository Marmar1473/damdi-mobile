# Customer inventory and build plan

Reviewed docs/api.md, live springdoc schemas on 8101–8103, frontend router, customer, cart, account, support and map sources on 20 December.

* Gate → sign in, registration, lockout, password reset, customer role check. Marketing landing, partner lead form and developer account shortcuts sit outside authenticated customer routes.
* Restaurants → name/cuisine search, rating reminder and dismissal, hours, pause and reopening, contact, prep, address, categories → dish detail with image, description, macros, weight, new/average and availability.
* Single restaurant basket → replace, change quantities, reconcile menu → checkout with last address, map/GPS, reverse lookup, 15 km service radius, phone, comment, cash/demo card, quote, review and safe retry.
* Orders → active/history, rateable flags → detail, line items and totals, address, payment, history, cancel CREATED, live location and two route legs with ETA, verified photo, repeat available items, final partial ratings within 14 days.
* Profile → name/phone, password, language/theme, support thread with bot and operator handoff, about, logout.

Build one activity with Hilt, typed Navigation Compose stacks for three tabs, secondary sheets, lifecycle-bound polling. An activity ViewModel owns immutable snapshots with DataStore persistence and Keystore protection. Retrofit uses generated serializers. MapLibre raster matches web config, with deployment tiles supplied separately. Shared spring press, image transitions, numeric totals and keyed lists preserve continuity. Verify JVM contracts, compile UI checks and measure minified output separately from device acceptance.
