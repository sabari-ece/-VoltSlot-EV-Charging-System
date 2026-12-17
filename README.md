⚡ VoltSlot — Smart EV Charging Slot Reservation & Dynamic Pricing System

VoltSlot is a full-stack Electric Vehicle (EV) charging slot booking and station management platform built using Core Java, MySQL (JDBC), a custom HTTP REST Server, and HTML/CSS/JavaScript. It solves EV range anxiety and station congestion for both EV Cars (CCS2) and EV Bikes/Scooters (TYPE_2).

🚀 Key Features

• Multi-Vehicle Support (Car & Bike): Automatically adapts energy requirements (~20 kWh for CCS2 Cars, ~4 kWh for TYPE_2 Bikes) and calculates real-time charging duration (kWh / kW) and estimated cost.
• Dynamic Surge Pricing Engine: Adjusts per-kWh tariffs in real time based on evening peak hours (6:00 PM – 10:00 PM), off-peak night discounts, and station occupancy (>75% demand surge).
• Concurrency-Safe Slot Locking: Implements MySQL row-level locking (SELECT ... FOR UPDATE) inside atomic JDBC transactions to prevent simultaneous double-bookings.
• 4-Digit Hardware Gun Unlock PIN: Generates a random 4-digit security PIN upon reservation to verify physical station check-in before unlocking the charging gun.
• 3-Tier Cancellation & Background Scheduler:
	• Pre-Cancel: User self-cancellation prior to check-in with a nominal ₹20 fee and instant charger release.
	• 15-Minute No-Show Auto-Cancel: Live UI countdown timer synced with a Java ScheduledExecutorService background thread that auto-cancels expired bookings after 15 minutes and applies a ₹50 penalty.
	• Double Check-In Protection: Strict state-machine validation (RESERVED ➔ CHECKED_IN ➔ COMPLETED).
• Live BMS Battery Telemetry & Digital Receipt: Simulates real-time battery charging progress (20% ➔ 100%) and generates downloadable .txt billing receipts.
• Station Owner Analytics Dashboard: Allows station owners to add new stations/chargers across cities and track total revenue and completed charging sessions.

🛠️ Tech Stack

• Backend: Core Java (JDK 17+), com.sun.net.httpserver REST API, ScheduledExecutorService
• Database: MySQL 8.0, JDBC (Transactions, Row-Level Locking, Relational Joins)
• Frontend: HTML5, CSS3 (Glassmorphism UI), Vanilla JavaScript

📂 Project Structure

Hide Code
Download diagram SVG
ASCII
VoltSlot-EV-Charging-System/
├── src/
│   ├── Main.java            # Entry point, background auto-cancel scheduler & console menu
│   ├── WebAppServer.java    # Built-in HTTP REST API server (port 8080)
│   ├── DBConnection.java    # MySQL JDBC database connection manager
│   ├── UserService.java     # Driver & Station Owner authentication and wallet management
│   ├── StationService.java  # Station/charger CRUD & dynamic surge pricing algorithm
│   └── BookingService.java  # Concurrency-safe booking, PIN check-in, billing & auto-cancel
└── index.html               # Multi-screen responsive web application UI
Use code with caution.

⚙️ How to Run Locally

1. Database Setup: Create a MySQL database named voltslot_db with tables users, stations, chargers, and bookings.
2. Configure Connection: Update your MySQL username and password in src/DBConnection.java.
3. Add MySQL Connector: Add mysql-connector-j JAR to your project dependencies.
4. Start Server: Run Main.java and open http://localhost:8080 in your browser.
