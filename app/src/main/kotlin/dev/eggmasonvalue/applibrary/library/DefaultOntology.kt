package dev.eggmasonvalue.applibrary.library

object DefaultOntology {
    const val CURRENT_VERSION = 2

    fun create(): Ontology =
        Ontology(
            version = CURRENT_VERSION,
            minSplitSize = 5,
            minFolderSize = 3,
            domains =
                listOf(
                    DomainSpec(
                        "finance",
                        "Finance",
                        "Banking, payments, lending, expense cards, investing, trading, and market research",
                        "Retail shopping, general news journalism, or government ID lockers",
                        listOf("Google Pay", "Chase Mobile", "Zerodha Kite", "Yahoo Finance"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "banking_payments",
                                    "Banking & Payments",
                                    "Bank accounts, UPI and instant payments, tap-to-pay wallets, credit card bills, loans, and corporate meal or expense cards",
                                    "Stock trading, mutual funds, portfolio analytics, or retail shopping checkout",
                                    listOf("Google Pay", "Apple Wallet", "PayPal", "Chase Mobile"),
                                ),
                                LeafSpec(
                                    "investing_markets",
                                    "Investing & Markets",
                                    "Stock brokerages, mutual funds, securities depositories, prediction markets, market charts, company research, earnings calls, and investing forums",
                                    "Everyday bank accounts, bill payments, or general business news publications",
                                    listOf("Robinhood", "Zerodha Kite", "TradingView", "Yahoo Finance"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "communication",
                        "Communication",
                        "Private and group messaging, phone and video calls, email, contacts, and telecom or TV subscriber accounts",
                        "Public social feeds, job search boards, or video streaming playback",
                        listOf("WhatsApp", "Gmail", "Discord", "MyJio"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "messaging_mail",
                                    "Messages & Mail",
                                    "Private and group chat messengers, community chat servers, SMS, phone dialers, contacts, video meetings, and email clients",
                                    "Public social media feeds, job boards, or telecom carrier billing",
                                    listOf("WhatsApp", "Telegram", "Discord", "Gmail", "Google Meet"),
                                ),
                                LeafSpec(
                                    "telecom_isp",
                                    "Telecom & TV Plans",
                                    "Mobile carrier, broadband ISP, SIM toolkit, DTH or cable subscriber account management, recharges, and telecom spam or DND controls",
                                    "Streaming video apps, general payment wallets, or chat messengers",
                                    listOf("MyJio", "Airtel Thanks", "T-Mobile", "SIM Toolkit"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "social",
                        "Social",
                        "Public social networks, interest forums, microblogging, and visual inspiration boards",
                        "Private or group chat messengers like WhatsApp, Telegram, or Discord; job boards; investing forums; or retail classifieds",
                        listOf("Reddit", "Instagram", "Pinterest", "Threads"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "social_forums",
                                    "Social",
                                    "Public social networks, interest forums, microblogging, and visual inspiration boards",
                                    "Private or group chat messengers like WhatsApp, Telegram, or Discord; job boards; investing forums; or retail classifieds",
                                    listOf("Reddit", "Instagram", "Pinterest", "Threads"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "careers",
                        "Careers",
                        "Job search, applications, professional networking, recruiting, and employer or salary reviews",
                        "General social feeds, document editors, or online courses",
                        listOf("LinkedIn", "Indeed", "Glassdoor", "Naukri"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "jobs_careers",
                                    "Careers",
                                    "Job search, applications, professional networking, recruiting, and employer or salary reviews",
                                    "General social feeds, document editors, or online courses",
                                    listOf("LinkedIn", "Indeed", "Glassdoor", "Naukri"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "shopping_food",
                        "Shopping & Food",
                        "Ordering meals and groceries, online retail marketplaces, secondhand classifieds, and booking live events or local home services",
                        "Payment-only launchers, passenger transport, or streaming video",
                        listOf("Amazon", "Swiggy", "Flipkart", "Ticketmaster"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "food_groceries",
                                    "Food & Groceries",
                                    "Restaurant food delivery, quick commerce, online groceries, and cafeteria or cafe ordering",
                                    "General retail marketplaces, event ticket booking, or corporate meal card wallets",
                                    listOf("Uber Eats", "Swiggy", "Instacart", "Blinkit"),
                                ),
                                LeafSpec(
                                    "shopping",
                                    "Shopping",
                                    "Retail e-commerce marketplaces, secondhand classifieds, device resale or trade-in, order tracking, and shopping price comparison",
                                    "Grocery or meal delivery, payment-only launchers, or travel booking",
                                    listOf("Amazon Shopping", "Flipkart", "eBay", "Craigslist"),
                                ),
                                LeafSpec(
                                    "events_services",
                                    "Events & Services",
                                    "Booking movie, concert, or live-event tickets, dining reservations, and on-demand home or local services",
                                    "Food delivery, streaming movies, or booking cabs, buses, trains, or flights",
                                    listOf("BookMyShow", "Ticketmaster", "OpenTable", "TaskRabbit"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "travel_maps",
                        "Travel & Maps",
                        "Maps, GPS navigation, compasses, ride-hailing, public transit, and booking intercity buses, trains, or flights",
                        "Driving lessons or courses, food delivery, finance apps, or event tickets",
                        listOf("Google Maps", "Uber", "Waze", "Expedia"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "maps_navigation",
                                    "Maps & Navigation",
                                    "Maps, turn-by-turn GPS routing, place lookup, and compass navigation",
                                    "Ride-hailing, intercity ticket booking, or driving theory courses",
                                    listOf("Google Maps", "Waze", "Organic Maps", "Compass"),
                                ),
                                LeafSpec(
                                    "rides_transit",
                                    "Rides & Transit",
                                    "Booking cabs, autos, bike taxis, intercity buses, trains, flights, or checking public transit schedules",
                                    "Map-only navigation, goods delivery, or driving courses",
                                    listOf("Uber", "Lyft", "Rapido", "redBus"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "media_entertainment",
                        "Media & Audio",
                        "Streaming video and TV, music, podcasts, audiobooks, audio recording or synthesis, and spectator sports scores",
                        "Playable video games, reading articles or e-books, cameras, or personal workout trackers",
                        listOf("YouTube", "Spotify", "Audible", "ESPN"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "video_tv",
                                    "Video & TV",
                                    "Streaming video, OTT television, TV guides, and local video playback",
                                    "Audio-only apps, video editors, or cinema ticket booking",
                                    listOf("YouTube", "Netflix", "Google TV", "VLC"),
                                ),
                                LeafSpec(
                                    "music_audio",
                                    "Music & Audio",
                                    "Music streaming, podcasts, audiobooks, radio, voice recorders, song recognition, audio synthesizers, and text-to-speech voice engines",
                                    "Video-first streaming, e-book readers, or company earnings calls",
                                    listOf("Spotify", "YouTube Music", "Apple Podcasts", "Audible", "Voice Recorder"),
                                ),
                                LeafSpec(
                                    "sports",
                                    "Sports",
                                    "Spectator sports scores, fixtures, motorsport timing, sports stats databases, and fantasy sports leagues",
                                    "Personal workout trackers, playable sports games, or live video streaming",
                                    listOf("ESPN", "Sofascore", "Formula 1", "Fantasy Premier League"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "news_reading",
                        "News & Reading",
                        "Journalism, business publications, newsletters, RSS feeds, encyclopedias, e-books, EPUB, and read-only PDF libraries",
                        "Document authoring or editing, stock brokerages, or audiobooks",
                        listOf("Google News", "Substack", "Kindle", "Feedly"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "news_reading_leaf",
                                    "News & Reading",
                                    "Journalism, business publications, newsletters, RSS feeds, encyclopedias, e-books, EPUB, and read-only PDF libraries",
                                    "Document authoring or editing, stock brokerages, or audiobooks",
                                    listOf("Google News", "Substack", "Kindle", "Feedly"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "games_domain",
                        "Games",
                        "Playable video games, puzzles, board games, competitive mental math, and brain-training games",
                        "Spectator sports scores, calculators, or educational courses",
                        listOf("Chess.com", "Monument Valley", "Sudoku", "Wordle"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "games",
                                    "Games",
                                    "Playable video games, puzzles, board games, competitive mental math, and brain-training games",
                                    "Spectator sports scores, calculators, or educational courses",
                                    listOf("Chess.com", "Monument Valley", "Sudoku", "Wordle"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "camera",
                        "Camera & Photos",
                        "Camera capture, photo galleries, photo and video editors, AR lens creation, and visual creative studios",
                        "Video playback, wallpaper packs, smart-glasses hardware companions, or AR measurement tools",
                        listOf("Google Camera", "Google Photos", "Snapseed", "Lightroom"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "camera_photos",
                                    "Camera & Photos",
                                    "Camera capture, photo galleries, photo and video editors, AR lens creation, and visual creative studios",
                                    "Video playback, wallpaper packs, smart-glasses hardware companions, or AR measurement tools",
                                    listOf("Google Camera", "Google Photos", "Snapseed", "Lightroom"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "productivity",
                        "Productivity",
                        "Writing and editing documents or notes, organizing tasks and schedules, and structured learning or translation",
                        "Read-only e-books or news, software development consoles, or playable games",
                        listOf("Google Docs", "Notion", "Google Calendar", "Duolingo"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "notes_docs",
                                    "Notes & Docs",
                                    "Authoring, syncing, or collaborating on notes, wikis, journals, documents, spreadsheets, slides, and cloud document drives",
                                    "Read-only e-book or PDF readers, local file managers, or dedicated calendars",
                                    listOf("Google Docs", "Google Drive", "Notion", "Google Keep"),
                                ),
                                LeafSpec(
                                    "tasks_calendar",
                                    "Tasks & Calendar",
                                    "To-do lists, reminders, calendars, scheduling, clocks, alarms, and sleep timers",
                                    "Freeform note editors, email inboxes, or workout logs",
                                    listOf("Google Calendar", "Todoist", "TickTick", "Clock"),
                                ),
                                LeafSpec(
                                    "learning",
                                    "Learning",
                                    "Structured courses, driving or skill lessons, exam prep, flashcards, language learning, dictionaries, and translation",
                                    "Playable puzzle games, read-only news, or general AI chatbots",
                                    listOf("Duolingo", "Khan Academy", "AnkiDroid", "Google Translate"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "ai_developer",
                        "AI & Developer",
                        "AI chatbots and agents, software development tools, terminals, cloud and web analytics consoles, developer docs, private mesh VPNs, torrents, and sideload updaters",
                        "Consumer privacy VPNs, mainstream app stores, or general document editors",
                        listOf("ChatGPT", "Gemini", "Termux", "Tailscale"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "ai_assistants",
                                    "AI Assistants",
                                    "General-purpose AI chatbots, AI research or voice assistants, AI agents, and on-device AI model labs",
                                    "Software development IDEs, web search engines, or image-only editors",
                                    listOf("ChatGPT", "Gemini", "Claude", "Perplexity"),
                                ),
                                LeafSpec(
                                    "dev_networking",
                                    "Dev & Networking",
                                    "Code editors, developer docs, terminals, SSH, cloud and web analytics consoles, private mesh VPNs, torrent clients, and sideload APK updaters",
                                    "Consumer privacy VPNs, mainstream app stores, or everyday file managers",
                                    listOf("Termux", "Tailscale", "Google Cloud Console", "Obtainium"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "health_fitness",
                        "Health & Fitness",
                        "Personal exercise and activity tracking, wellness metrics, doctor consultations, lab tests, and online pharmacies",
                        "Spectator sports scores, wallpaper apps, or smartwatch setup companions",
                        listOf("Strava", "Fitbit", "Practo", "MyFitnessPal"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "fitness_workouts",
                                    "Fitness & Workouts",
                                    "Personal exercise tracking, workout coaching, gym logs, activity rings, and personal health metrics",
                                    "Spectator sports scores, clinic bookings, wallpaper apps, or smartwatch firmware setup",
                                    listOf("Strava", "Fitbit", "Nike Run Club", "Google Fit"),
                                ),
                                LeafSpec(
                                    "medical_pharmacy",
                                    "Medical & Pharmacy",
                                    "Doctor appointments, telemedicine, lab diagnostics, prescriptions, and buying medicines",
                                    "Workout coaching, ordinary groceries, or government ID lockers",
                                    listOf("Practo", "Apollo 24/7", "PharmEasy", "CVS Pharmacy"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "security_id",
                        "Security & ID",
                        "Password managers, 2FA authenticators, consumer privacy VPNs and firewalls, government ID lockers, and personal safety",
                        "Private mesh networking, general web browsers, banking apps, or ordinary device settings",
                        listOf("Bitwarden", "Proton VPN", "DigiLocker", "Google Authenticator"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "passwords_auth",
                                    "Passwords & Auth",
                                    "Password managers, passkey vaults, autofill providers, and 2FA or TOTP authenticators",
                                    "Bank logins, government identity documents, or VPNs",
                                    listOf("Bitwarden", "1Password", "Google Authenticator", "Authy"),
                                ),
                                LeafSpec(
                                    "vpn_privacy",
                                    "Privacy & VPN",
                                    "Consumer VPNs for public internet privacy, local firewalls, and DNS filtering",
                                    "Private work or mesh VPNs like Tailscale, general web browsers, or password vaults",
                                    listOf("Proton VPN", "Mullvad VPN", "NordVPN", "NetGuard"),
                                ),
                                LeafSpec(
                                    "gov_id_safety",
                                    "Gov ID & Safety",
                                    "Government identity and document lockers, personal emergency safety, and find-my-device trackers",
                                    "Password vaults, medical consultations, or general maps",
                                    listOf("DigiLocker", "mAadhaar", "Personal Safety", "Find My Device"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "device_setup",
                        "Device & Utilities",
                        "Home-screen customization, wearables and hardware companions, web browsers and search, and local or system utilities",
                        "Developer sideload tools, consumer VPNs, or specialist web apps with their own primary purpose",
                        listOf("Nova Launcher", "Pixel Watch", "Chrome", "Files"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "launchers_theming",
                                    "Customization",
                                    "Home-screen launchers, icon packs, live wallpapers, theme editors, widgets, and shortcut makers",
                                    "Smartwatch faces or hardware companions, photo editors, or developer tools",
                                    listOf("Nova Launcher", "Niagara Launcher", "Backdrops", "Shortcut Maker"),
                                ),
                                LeafSpec(
                                    "wearables_hardware",
                                    "Wearables & Devices",
                                    "Pairing, configuring, or updating smartwatches, watch faces, earbuds, smart glasses, casting, and smart-home gear",
                                    "Personal workout analytics, phone-only theming, or camera capture apps",
                                    listOf("Pixel Watch", "Galaxy Wearable", "Sony Sound Connect", "Google Home"),
                                ),
                                LeafSpec(
                                    "browsers_search",
                                    "Browsers & Search",
                                    "General-purpose web browsers and general web search apps across unrelated sites",
                                    "Installed web apps (PWAs) for a specific service; classify those by the service they provide",
                                    listOf("Chrome", "Firefox", "Vivaldi", "Google Search"),
                                ),
                                LeafSpec(
                                    "utilities_system",
                                    "Utilities & System",
                                    "Local file managers, calculators, weather, AR measurement, tally counters, system settings, quick settings tiles, device tips, cloud storage subscriptions, and mainstream app stores",
                                    "Document editors, sideload updaters, launchers, or hardware companions",
                                    listOf("Files", "Calculator", "Weather", "Settings", "Google Play Store"),
                                ),
                            ),
                    ),
                ),
        )

    /** Detects the unmodified v1 bundled ontology so existing installs upgrade seamlessly. */
    fun isUnmodifiedV1(ontology: Ontology): Boolean =
        ontology.version == 1 &&
            ontology.minSplitSize == 4 &&
            ontology.minFolderSize == 3 &&
            ontology.domains.size == 12 &&
            ontology.domains
                .firstOrNull()
                ?.leaves
                ?.firstOrNull()
                ?.examples
                ?.firstOrNull() == "Navi (com.naviapp)"
}
