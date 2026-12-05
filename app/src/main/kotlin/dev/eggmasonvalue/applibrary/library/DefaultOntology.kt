package dev.eggmasonvalue.applibrary.library

object DefaultOntology {
    fun create(): Ontology =
        Ontology(
            domains =
                listOf(
                    DomainSpec(
                        "finance",
                        "Finance",
                        "Banking, UPI, consumer lending, expense cards and investing or market research",
                        "Retail shopping, general business journalism or public ID services",
                        listOf("Navi", "Zeta", "Quartr", "Zerodha"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "banking_payments",
                                    "Banking & Payments",
                                    "Bank accounts, UPI, tap-to-pay, wallets, loans, card bills and corporate meal or expense cards",
                                    "Stock trading, portfolio analytics, or restaurant ordering even if the app takes payments",
                                    listOf(
                                        "Navi (com.naviapp)",
                                        "Zeta (in.zeta.android)",
                                        "CRED",
                                        "PhonePe",
                                        "Google Pay",
                                        "Amazon Pay launcher",
                                    ),
                                ),
                                LeafSpec(
                                    "investing_markets",
                                    "Investing & Markets",
                                    "Brokerage, mutual funds, depositories, market research, company earnings calls and investing forums",
                                    "Bank transfers, bill payment, or general business journalism and newsletters",
                                    listOf(
                                        "Zerodha Kite",
                                        "Groww",
                                        "Quartr (se.quartr.android)",
                                        "ValuePickr (forum.valuepickr.com)",
                                        "Screener.in",
                                    ),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "communication",
                        "Communication",
                        "Direct messaging, phone or video calls, email, and managing SIM, mobile or broadband service",
                        "Public social feeds, work scheduling or general-purpose browsing",
                        listOf("WhatsApp", "Gmail", "MyJio"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "messaging_calls",
                                    "Messaging & Calls",
                                    "Private or group chat, SMS, dialer, contacts, VoIP and video meetings",
                                    "Public feeds and communities, email inboxes or carrier billing",
                                    listOf("WhatsApp", "Signal", "Google Meet", "Google Messages"),
                                ),
                                LeafSpec(
                                    "email",
                                    "Email",
                                    "Sending, receiving and managing email or multiple mailboxes",
                                    "Instant messaging, standalone calendars or read-only newsletters",
                                    listOf("Gmail", "Outlook Mail", "Proton Mail", "Thunderbird"),
                                ),
                                LeafSpec(
                                    "telecom_isp",
                                    "Telecom & ISP",
                                    "Mobile carrier or broadband accounts, recharge, plans, SIM or eSIM administration and telecom DND",
                                    "General wallets, dialers or streaming services from a carrier",
                                    listOf("MyJio", "Airtel Thanks", "Vi", "TRAI DND"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "social_careers",
                        "Social & Careers",
                        "Public social feeds, communities, interest discovery, job search and professional recruiting",
                        "Private calls and chat, specialist investment forums or personal task management",
                        listOf("Instagram", "Reddit", "LinkedIn"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "social_forums",
                                    "Social & Forums",
                                    "Following public feeds, posting to communities and visual discovery or inspiration",
                                    "Private messaging, job applications or forums primarily for investing research",
                                    listOf("Instagram", "Reddit", "Pinterest", "Threads"),
                                ),
                                LeafSpec(
                                    "jobs_careers",
                                    "Jobs & Careers",
                                    "Job search, applications, professional networking, recruitment and salary or employer reviews",
                                    "Generic social feeds, work documents or educational courses",
                                    listOf("LinkedIn", "Naukri", "Glassdoor", "Indeed"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "shopping_food",
                        "Shopping & Food",
                        "Buying products, ordering meals and groceries, and booking entertainment, dining or home services",
                        "Payment rails, passenger transport or simply watching streaming video",
                        listOf("Swiggy", "Flipkart", "District", "Urban Company"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "food_groceries",
                                    "Food & Groceries",
                                    "Restaurant delivery and takeaway, groceries, quick commerce and cafeteria or cafe orders",
                                    "Dining reservations and event tickets, general marketplaces or employee meal card wallets",
                                    listOf("Zomato delivery", "Swiggy", "Blinkit", "Zepto", "BigBasket"),
                                ),
                                LeafSpec(
                                    "shopping",
                                    "Shopping",
                                    "Retail marketplaces, product classifieds, resale and trade-in, order tracking and price comparison",
                                    "UPI wallets, immediate grocery delivery, restaurant booking or travel tickets",
                                    listOf("Amazon Shopping launcher", "Flipkart", "Meesho", "OLX", "Cashify"),
                                ),
                                LeafSpec(
                                    "events_services",
                                    "Events & Services",
                                    "Booking cinemas, concerts, live events, dining reservations or at-home services",
                                    "Meal delivery, streaming movies, or booking cabs, trains or flights",
                                    listOf("District (com.application.zomato.district", "district.in)", "BookMyShow", "Urban Company"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "travel_maps",
                        "Travel & Maps",
                        "Finding places and routes, hiring local rides, and booking passenger journeys",
                        "Finance brands such as Navi, delivery of goods or event tickets",
                        listOf("Google Maps", "Namma Yatri", "IRCTC Rail Connect"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "maps_navigation",
                                    "Maps & Navigation",
                                    "Maps, routing, turn-by-turn GPS, location lookup and compass navigation",
                                    "Apps primarily for hiring rides or buying passenger tickets; Navi is a finance brand",
                                    listOf("Google Maps", "Organic Maps", "Mappls", "Waze"),
                                ),
                                LeafSpec(
                                    "rides_transit",
                                    "Rides & Transit",
                                    "Booking cabs, autos, bike taxis, intercity buses, trains and flights or checking public transit",
                                    "Map-only navigation, delivery dispatch or entertainment tickets",
                                    listOf("Namma Yatri (in.juspay.nammayatri)", "Uber", "Ola", "Rapido", "redBus", "IRCTC Rail Connect"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "media_news",
                        "Media & News",
                        "Watching video, listening to audio, reading publications, following spectator sports or playing games",
                        "Creating photos, authoring documents, researching specific investments or tracking personal workouts",
                        listOf("YouTube", "Spotify", "The Ken", "Matiks"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "video_tv",
                                    "Video & TV",
                                    "Streaming video and OTT television, TV guides and playback of local video",
                                    "Audio-first apps, video editors or tickets for in-person screenings",
                                    listOf("YouTube", "Netflix", "JioHotstar", "VLC video player"),
                                ),
                                LeafSpec(
                                    "music_audio",
                                    "Music & Audio",
                                    "Music, podcasts, audiobooks, radio, audio recording and audio-first tools",
                                    "Video-first streaming, e-books and specialist market earnings audio",
                                    listOf("Spotify", "YouTube Music", "Pocket Casts", "Audible", "Voice Recorder"),
                                ),
                                LeafSpec(
                                    "news_reading",
                                    "News & Reading",
                                    "Journalism, business journalism, newsletters, RSS, e-books, EPUB and read-only PDF libraries",
                                    "Document editing, market research and filings, or audiobooks",
                                    listOf(
                                        "The Ken (com.ken.core",
                                        "the-ken.com)",
                                        "Vayana (com.vayana.app)",
                                        "Kindle",
                                        "Feedly",
                                        "Google News",
                                    ),
                                ),
                                LeafSpec(
                                    "sports",
                                    "Sports",
                                    "Spectator sports news and scores, fixtures, motorsport timing and fantasy leagues",
                                    "Personal training metrics, playable sports games or sports video streaming as the primary purpose",
                                    listOf("Cricbuzz", "ESPNcricinfo", "Formula 1", "Dream11"),
                                ),
                                LeafSpec(
                                    "games",
                                    "Games",
                                    "Playable games, puzzles, competitive mental arithmetic and brain-training with game loops",
                                    "Exam preparation, calculators and live sports results",
                                    listOf("Matiks (com.matiks.app)", "Sudoku", "Chess.com", "Lumosity"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "camera",
                        "Camera & Photos",
                        "Capturing photos and videos, browsing a gallery, and visual editing or creation",
                        "Video playback, camera permissions used only for calls or QR codes, and cloud document drives",
                        listOf("Nocta", "Google Camera", "Snapseed"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "camera_photos",
                                    "Camera & Photos",
                                    "Manual and computational cameras, galleries, photo and video editors, and visual creative studios",
                                    "Streaming media, video calls, wallpaper apps or document-focused cloud drives",
                                    listOf("Nocta (com.cafesarris.nocta)", "Google Camera", "Google Photos", "Snapseed", "Lightroom"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "productivity",
                        "Productivity",
                        "Writing and collaborating on documents, organizing tasks or time, and structured learning or translation",
                        "Reading-only publications, software development consoles or puzzle games",
                        listOf("Google Docs", "Google Calendar", "Duolingo"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "notes_docs",
                                    "Notes & Docs",
                                    "Authoring, syncing or collaborating on notes, wikis, journals, documents, spreadsheets or slides, and document-centric cloud drives",
                                    "Reading-only PDF or e-book apps, device file browsers and dedicated calendars",
                                    listOf(
                                        "Google Docs (com.google.android.apps.docs.editors.docs)",
                                        "Sheets",
                                        "Google Drive",
                                        "Notion",
                                        "OneNote",
                                    ),
                                ),
                                LeafSpec(
                                    "tasks_calendar",
                                    "Tasks & Calendar",
                                    "To-do lists, reminders, scheduling, agendas, clocks and alarms",
                                    "Freeform note editors, email inboxes or recording exercise sessions",
                                    listOf("Google Calendar", "Todoist", "TickTick", "Clock"),
                                ),
                                LeafSpec(
                                    "learning",
                                    "Learning",
                                    "Courses, exam prep, flashcards, language learning, dictionaries and translation",
                                    "Playable brain-training puzzles, read-only newsletters or general AI chatbots",
                                    listOf("Duolingo", "AnkiDroid", "Khan Academy", "Google Translate"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "ai_developer",
                        "AI & Developer",
                        "General AI assistants and agents, coding, terminal or cloud operations, network administration and sideload tooling",
                        "Consumer VPN privacy, normal app-store browsing and general document editing",
                        listOf("ChatGPT", "Cursor", "Termux", "Tailscale", "Obtainium"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "ai_assistants",
                                    "AI Assistants",
                                    "General-purpose AI chat, on-device model labs and autonomous office or research assistants",
                                    "Code editors whose main purpose is software development, or single-purpose translation apps",
                                    listOf("ChatGPT", "Gemini", "Claude", "Google AI Edge Gallery"),
                                ),
                                LeafSpec(
                                    "dev_networking",
                                    "Dev & Networking",
                                    "Code tools, cloud consoles, SSH, terminals, private VPN mesh or remote access, torrents and sideload APK updaters",
                                    "Consumer VPNs for public internet privacy, default app stores or browser-only navigation",
                                    listOf("Tailscale", "Termux", "JuiceSSH", "Obtainium", "Cursor (cursor.com)"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "health_fitness",
                        "Health & Fitness",
                        "Personal exercise, activity and health tracking, care appointments, lab tests and pharmacies",
                        "Spectator sports, general grocery shops or companion apps for configuring hardware",
                        listOf("Strava", "Health Connect", "Practo", "Tata 1mg"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "fitness_workouts",
                                    "Fitness & Workouts",
                                    "Personal activity tracking, workout coaching, gym logs, training plans and health metrics",
                                    "Sports scores, clinic bookings or watch setup and firmware",
                                    listOf("Strava", "Google Fit", "Hevy", "Nike Run Club"),
                                ),
                                LeafSpec(
                                    "medical_pharmacy",
                                    "Medical & Pharmacy",
                                    "Doctor appointments, telemedicine, lab tests, prescriptions and buying medicines",
                                    "Workout coaching, ordinary groceries or government identity wallets",
                                    listOf("Practo", "Tata 1mg", "Apollo 24×7", "PharmEasy"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "security_id",
                        "Security & ID",
                        "Credentials, consumer privacy and firewall tools, public identification, emergency or lost-device safety",
                        "Private network administration, banking accounts or ordinary device settings",
                        listOf("Bitwarden", "Proton VPN", "DigiLocker"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "passwords_auth",
                                    "Passwords & Auth",
                                    "Password managers, passkey vaults, autofill and 2FA or TOTP authenticators",
                                    "Bank-specific login screens, government identity documents or VPNs",
                                    listOf("Bitwarden", "1Password", "Google Authenticator", "Aegis"),
                                ),
                                LeafSpec(
                                    "vpn_privacy",
                                    "Privacy & VPN",
                                    "Consumer VPNs for public internet privacy, local firewalls, DNS filtering and privacy controls",
                                    "Private mesh networking, SSH and remote infrastructure access even if a VpnService is used",
                                    listOf("Proton VPN", "Mullvad VPN", "NordVPN", "NetGuard"),
                                ),
                                LeafSpec(
                                    "gov_id_safety",
                                    "Gov ID & Safety",
                                    "Government identity and document lockers, personal emergencies and lost-device location",
                                    "Password vaults, medical consultations or general navigation",
                                    listOf("DigiLocker", "mAadhaar", "Android Personal Safety", "Find Hub"),
                                ),
                            ),
                    ),
                    DomainSpec(
                        "device_setup",
                        "Device & Setup",
                        "Home-screen customization, accessory setup, general web browsing and local or system tools",
                        "Developer sideload tools, consumer VPNs and specialist web apps with their own primary purpose",
                        listOf("Nova Launcher", "Pixel Watch", "Chrome", "Files by Google"),
                        leaves =
                            listOf(
                                LeafSpec(
                                    "launchers_theming",
                                    "Customization",
                                    "Home-screen launchers, icon packs, wallpapers, themes, widgets and shortcut makers",
                                    "Hardware companions, photo editors or developer package updaters",
                                    listOf("Nova Launcher", "Lawnchair", "Shortcut Maker", "Backdrops"),
                                ),
                                LeafSpec(
                                    "wearables_hardware",
                                    "Wearables & Devices",
                                    "Pairing, configuring or updating watches, watchfaces, earbuds, smart glasses, casting and smart-home gear",
                                    "Personal workout analytics, phone-only theming or media libraries",
                                    listOf(
                                        "Google Pixel Watch",
                                        "Galaxy Wearable",
                                        "Sony Sound Connect",
                                        "Meta AI glasses companion",
                                        "Google Home",
                                    ),
                                ),
                                LeafSpec(
                                    "browsers_search",
                                    "Browsers & Search",
                                    "General web browsers and web search engines across unrelated sites",
                                    "Installed WebAPKs for a specific service: classify by the start URL host and service, not Chrome shell",
                                    listOf("Chrome", "Firefox", "Brave", "DuckDuckGo"),
                                ),
                                LeafSpec(
                                    "utilities_system",
                                    "Utilities & System",
                                    "General file managers, calculators, weather, measurement, text-to-speech, system settings and mainstream app stores",
                                    "Documents and cloud drives, sideload updaters, launchers and accessories with dedicated categories",
                                    listOf("Files by Google", "Calculator", "Pixel Weather", "Android Settings", "Google Play Store"),
                                ),
                            ),
                    ),
                ),
        )
}
