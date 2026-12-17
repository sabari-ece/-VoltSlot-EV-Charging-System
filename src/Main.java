import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        UserService userService = new UserService();
        StationService stationService = new StationService();
        BookingService bookingService = new BookingService();

        // Run Auto-Cancel No-Show Penalty every 1 minute in the background
        java.util.concurrent.ScheduledExecutorService scheduler = java.util.concurrent.Executors.newScheduledThreadPool(1);
        scheduler.scheduleAtFixedRate(bookingService::autoCancelExpiredBookings, 0, 1, java.util.concurrent.TimeUnit.MINUTES);

        try {
            WebAppServer.startServer();
        } catch (Exception e) {
            System.out.println("Web UI Error: " + e.getMessage());
        }

        while (true) {
            System.out.println("\n=== VOLTSLOT EV CHARGING SYSTEM ===");
            System.out.println("1. Register (New User / Station Owner)");
            System.out.println("2. Login");
            System.out.println("3. View Live Stations & Dynamic Prices");
            System.out.println("4. Exit");
            System.out.print("Choose an option: ");

            int choice = sc.nextInt();
            sc.nextLine();

            if (choice == 1) {
                System.out.print("Enter Name: ");
                String name = sc.nextLine();
                System.out.print("Enter Email: ");
                String email = sc.nextLine();
                System.out.print("Enter Password: ");
                String password = sc.nextLine();
                System.out.print("Enter Role (USER / OWNER): ");
                String role = sc.nextLine();
                userService.registerUser(name, email, password, role);

            } else if (choice == 2) {
                System.out.print("Enter Email: ");
                String email = sc.nextLine();
                System.out.print("Enter Password: ");
                String password = sc.nextLine();

                int userId = userService.loginUser(email, password);
                if (userId != -1) {
                    while (true) {
                        System.out.println("\n--- VOLTSLOT DASHBOARD ---");
                        System.out.println("1. Add Charging Station (Owner)");
                        System.out.println("2. Add Charger to Station (Owner)");
                        System.out.println("3. View Live Stations & Dynamic Prices");
                        System.out.println("4. Book a Charging Slot (User)");
                        System.out.println("5. Check-In at Station (Start Charging)");
                        System.out.println("6. Complete Charging & Pay Bill");
                        System.out.println("7. View My Bookings");
                        System.out.println("8. Logout");
                        System.out.print("Select action: ");
                        int action = sc.nextInt();
                        sc.nextLine();

                        if (action == 1) {
                            System.out.print("Station Name: ");
                            String sName = sc.nextLine();
                            System.out.print("Location: ");
                            String loc = sc.nextLine();
                            System.out.print("Base Price per kWh: ");
                            double price = sc.nextDouble();
                            stationService.addStation(sName, loc, price);
                        } else if (action == 2) {
                            stationService.viewAllStations();
                            System.out.print("Enter Station ID: ");
                            int stId = sc.nextInt();
                            sc.nextLine();
                            System.out.print("Connector Type (CCS2 / TYPE_2): ");
                            String type = sc.nextLine();
                            System.out.print("Charger Power in kW: ");
                            double kw = sc.nextDouble();
                            stationService.addCharger(stId, type, kw);
                        } else if (action == 3) {
                            stationService.viewAllStations();
                        } else if (action == 4) {
                            stationService.viewAllStations();
                            System.out.print("Enter Station ID to view chargers: ");
                            int stId = sc.nextInt();
                            bookingService.viewAvailableChargers(stId);
                            System.out.print("Enter Charger ID to book: ");
                            int chId = sc.nextInt();
                            System.out.print("How many units (kWh) do you need?: ");
                            double kwh = sc.nextDouble();
                            bookingService.reserveSlot(userId, chId, kwh);
                        } else if (action == 5) {
                            bookingService.viewMyBookings(userId);
                            System.out.print("Enter Booking ID to Check-In: ");
                            int bId = sc.nextInt();
                            System.out.print("Enter 4-Digit Charger PIN: ");
                            String pin = sc.next();
                            System.out.println(bookingService.checkInBooking(userId, bId, pin));

                        } else if (action == 6) {
                            bookingService.viewMyBookings(userId);
                            System.out.print("Enter Booking ID to Complete: ");
                            int bId = sc.nextInt();
                            System.out.print("Enter Actual Units (kWh) Consumed: ");
                            double actualKwh = sc.nextDouble();
                            bookingService.completeCharging(userId, bId, actualKwh);
                        } else if (action == 7) {
                            bookingService.viewMyBookings(userId);
                        } else if (action == 8) {
                            break;
                        }
                    }
                }

            } else if (choice == 3) {
                stationService.viewAllStations();

            } else if (choice == 4) {
                System.out.println("Thank you for using VoltSlot!");
                break;
            }
        }
        sc.close();
    }
}
