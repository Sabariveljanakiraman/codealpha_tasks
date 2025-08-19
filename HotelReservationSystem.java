import java.io.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/*
  HotelReservationSystem.java
  - Console-based hotel reservation simulation
  - Room categories: STANDARD, DELUXE, SUITE
  - Search availability, make & cancel bookings
  - Payment simulation (mock)
  - Save/load bookings to CSV
  Compile: javac HotelReservationSystem.java
  Run:     java HotelReservationSystem
*/

enum RoomCategory { STANDARD, DELUXE, SUITE }

class Room {
    private final int id;
    private final RoomCategory category;
    private final double ratePerNight;
    private final int capacity;

    public Room(int id, RoomCategory category, double ratePerNight, int capacity) {
        this.id = id;
        this.category = category;
        this.ratePerNight = ratePerNight;
        this.capacity = capacity;
    }
    public int getId() { return id; }
    public RoomCategory getCategory() { return category; }
    public double getRatePerNight() { return ratePerNight; }
    public int getCapacity() { return capacity; }
    @Override public String toString() {
        return String.format("Room[%d, %s, cap:%d, rate:%.2f]", id, category, capacity, ratePerNight);
    }
}

class Booking {
    private final String bookingId;
    private final String guestName;
    private final int roomId;
    private final LocalDate checkIn, checkOut;
    private final double totalAmount;
    private final boolean paid;
    private final LocalDate createdAt;

    public Booking(String bookingId, String guestName, int roomId, LocalDate checkIn, LocalDate checkOut,
                   double totalAmount, boolean paid, LocalDate createdAt) {
        this.bookingId = bookingId;
        this.guestName = guestName;
        this.roomId = roomId;
        this.checkIn = checkIn;
        this.checkOut = checkOut;
        this.totalAmount = totalAmount;
        this.paid = paid;
        this.createdAt = createdAt;
    }
    public String getBookingId() { return bookingId; }
    public String getGuestName() { return guestName; }
    public int getRoomId() { return roomId; }
    public LocalDate getCheckIn() { return checkIn; }
    public LocalDate getCheckOut() { return checkOut; }
    public double getTotalAmount() { return totalAmount; }
    public boolean isPaid() { return paid; }
    public LocalDate getCreatedAt() { return createdAt; }

    public String toCsv() {
        return String.join(",",
            bookingId,
            escape(guestName),
            String.valueOf(roomId),
            checkIn.toString(),
            checkOut.toString(),
            String.format(Locale.ROOT,"%.2f", totalAmount),
            paid ? "1" : "0",
            createdAt.toString()
        );
    }
    public static Booking fromCsv(String line) {
        // bookingId,guest,roomId,checkIn,checkOut,total,paid,createdAt
        String[] p = splitCsv(line);
        if (p.length < 8) return null;
        return new Booking(
            p[0], unescape(p[1]),
            Integer.parseInt(p[2]),
            LocalDate.parse(p[3]),
            LocalDate.parse(p[4]),
            Double.parseDouble(p[5]),
            "1".equals(p[6]),
            LocalDate.parse(p[7])
        );
    }

    private static String escape(String s) { return s.replace("\"","\"\""); }
    private static String unescape(String s) { return s; }
    private static String[] splitCsv(String line) {
        // very small CSV splitter (no quotes expected except double-quote escapes)
        return line.split(",", -1);
    }
    @Override public String toString() {
        return String.format("Booking[%s] Guest:%s Room:%d %s -> %s Paid:%s Total:%.2f",
            bookingId, guestName, roomId, checkIn, checkOut, paid ? "YES" : "NO", totalAmount);
    }
}

class Hotel {
    private final List<Room> rooms = new ArrayList<>();
    private final Map<String, Booking> bookings = new LinkedHashMap<>();
    private final DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;

    public Hotel() {
        seedRooms();
    }
    private void seedRooms() {
        // create a small inventory (IDs are unique)
        rooms.add(new Room(101, RoomCategory.STANDARD, 3000, 2));
        rooms.add(new Room(102, RoomCategory.STANDARD, 3000, 2));
        rooms.add(new Room(201, RoomCategory.DELUXE, 5000, 3));
        rooms.add(new Room(202, RoomCategory.DELUXE, 5200, 3));
        rooms.add(new Room(301, RoomCategory.SUITE, 9000, 4));
    }

    public List<Room> getAllRooms() { return Collections.unmodifiableList(rooms); }

    public List<Room> searchAvailable(RoomCategory category, LocalDate from, LocalDate to) {
        List<Room> res = new ArrayList<>();
        for (Room r : rooms) {
            if (category != null && r.getCategory() != category) continue;
            if (isRoomAvailable(r.getId(), from, to)) res.add(r);
        }
        return res;
    }

    public boolean isRoomAvailable(int roomId, LocalDate from, LocalDate to) {
        // check overlap with existing bookings (exclusive of checkout date)
        for (Booking b : bookings.values()) {
            if (b.getRoomId() != roomId) continue;
            if (datesOverlap(from, to, b.getCheckIn(), b.getCheckOut())) return false;
        }
        return true;
    }

    private boolean datesOverlap(LocalDate a1, LocalDate a2, LocalDate b1, LocalDate b2) {
        // assume [a1,a2) and [b1,b2) intervals (checkOut exclusive)
        return !a2.isBefore(b1) && !b2.isBefore(a1) && !(a2.equals(b1) || b2.equals(a1) && a2.equals(b1));
        // simpler overlap: return !(a2.compareTo(b1) <= 0 || b2.compareTo(a1) <= 0); but careful with equals
    }

    public Booking makeBooking(String guestName, int roomId, LocalDate checkIn, LocalDate checkOut, boolean payNow) {
        Room room = findRoom(roomId);
        if (room == null) throw new IllegalArgumentException("No such room");
        if (!isRoomAvailable(roomId, checkIn, checkOut)) return null;
        long nights = Math.max(1, java.time.temporal.ChronoUnit.DAYS.between(checkIn, checkOut));
        double total = nights * room.getRatePerNight();
        boolean paid = false;
        if (payNow) {
            paid = PaymentSimulator.processPayment(guestName, total);
        }
        String id = generateBookingId();
        Booking b = new Booking(id, guestName, roomId, checkIn, checkOut, total, paid, LocalDate.now());
        bookings.put(id, b);
        return b;
    }

    public boolean cancelBooking(String bookingId) {
        Booking b = bookings.remove(bookingId);
        return b != null;
    }

    public Room findRoom(int roomId) {
        for (Room r : rooms) if (r.getId() == roomId) return r;
        return null;
    }

    public Collection<Booking> allBookings() { return Collections.unmodifiableCollection(bookings.values()); }

    public Booking getBooking(String id) { return bookings.get(id); }

    private String generateBookingId() {
        return "BKG-" + (1000 + bookings.size() + new Random().nextInt(9000));
    }

    // Persistence
    public void saveBookings(String path) throws IOException {
        try (PrintWriter out = new PrintWriter(new FileWriter(path))) {
            for (Booking b : bookings.values()) out.println(b.toCsv());
        }
    }
    public void loadBookings(String path) throws IOException {
        File f = new File(path);
        if (!f.exists()) return;
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = br.readLine()) != null) {
                Booking b = Booking.fromCsv(line);
                if (b != null) bookings.put(b.getBookingId(), b);
            }
        }
    }
}

class PaymentSimulator {
    public static boolean processPayment(String customer, double amount) {
        // Very simple pretend payment: always succeed if amount < some huge value
        System.out.printf("Processing payment for %s: ₹%.2f ... ", customer, amount);
        try { Thread.sleep(400); } catch (InterruptedException ignored) {}
        boolean success = amount >= 0;
        System.out.println(success ? "OK" : "FAILED");
        return success;
    }
}

public class HotelReservationSystem {
    private static final Hotel hotel = new Hotel();
    private static final Scanner sc = new Scanner(System.in);
    private static final String BOOKINGS_FILE = "bookings.csv";
    private static final DateTimeFormatter DF = DateTimeFormatter.ISO_LOCAL_DATE;

    public static void main(String[] args) {
        // load bookings if present
        try { hotel.loadBookings(BOOKINGS_FILE); } catch (Exception e) { System.out.println("Load failed: " + e.getMessage()); }
        System.out.println("=== Welcome to Mini Hotel Reservation System ===");
        while (true) {
            printMenu();
            String choice = sc.nextLine().trim();
            switch (choice) {
                case "1": listRooms(); break;
                case "2": searchAvail(); break;
                case "3": bookRoom(); break;
                case "4": viewBookings(); break;
                case "5": cancelBooking(); break;
                case "6": save(); break;
                case "0": exit(); return;
                default: System.out.println("Invalid choice."); 
            }
        }
    }

    private static void printMenu() {
        System.out.println("\nMenu:");
        System.out.println("1) List all rooms");
        System.out.println("2) Search availability");
        System.out.println("3) Make a booking");
        System.out.println("4) View bookings");
        System.out.println("5) Cancel booking");
        System.out.println("6) Save bookings");
        System.out.println("0) Exit");
        System.out.print("Choose: ");
    }

    private static void listRooms() {
        System.out.println("\nRooms:");
        for (Room r : hotel.getAllRooms()) System.out.println("  " + r);
    }

    private static void searchAvail() {
        RoomCategory cat = askCategoryNullable();
        LocalDate from = askDate("Check-in date (YYYY-MM-DD): ");
        LocalDate to = askDate("Check-out date (YYYY-MM-DD): ");
        if (!validateRange(from, to)) return;
        List<Room> avail = hotel.searchAvailable(cat, from, to);
        if (avail.isEmpty()) System.out.println("No rooms available for that period.");
        else {
            System.out.println("Available rooms:");
            for (Room r : avail) System.out.println("  " + r);
        }
    }

    private static void bookRoom() {
        System.out.print("Guest name: "); String guest = sc.nextLine().trim();
        RoomCategory cat = askCategoryNullable();
        LocalDate from = askDate("Check-in date (YYYY-MM-DD): ");
        LocalDate to = askDate("Check-out date (YYYY-MM-DD): ");
        if (!validateRange(from, to)) return;
        List<Room> avail = hotel.searchAvailable(cat, from, to);
        if (avail.isEmpty()) { System.out.println("No rooms available."); return; }
        System.out.println("Choose room ID from available:");
        for (Room r : avail) System.out.println("  " + r);
        System.out.print("Room ID: ");
        int rid = Integer.parseInt(sc.nextLine().trim());
        boolean payNow = askYesNo("Pay now? (y/n): ");
        Booking b = hotel.makeBooking(guest, rid, from, to, payNow);
        if (b == null) System.out.println("Failed to create booking. Room may no longer be available.");
        else {
            System.out.println("Booking created:");
            System.out.println("  " + b);
        }
    }

    private static void viewBookings() {
        System.out.println("\nBookings:");
        for (Booking b : hotel.allBookings()) System.out.println("  " + b);
    }

    private static void cancelBooking() {
        System.out.print("Enter booking ID to cancel: ");
        String id = sc.nextLine().trim();
        Booking b = hotel.getBooking(id);
        if (b == null) { System.out.println("No such booking."); return; }
        boolean confirm = askYesNo("Confirm cancel booking " + id + " (y/n): ");
        if (!confirm) { System.out.println("Cancelled by user."); return; }
        boolean ok = hotel.cancelBooking(id);
        System.out.println(ok ? "Booking cancelled." : "Cancel failed.");
    }

    private static void save() {
        try { hotel.saveBookings(BOOKINGS_FILE); System.out.println("Saved bookings to " + BOOKINGS_FILE); }
        catch (IOException e) { System.out.println("Save failed: " + e.getMessage()); }
    }

    private static void exit() {
        if (askYesNo("Save bookings before exit? (y/n): ")) save();
        System.out.println("Goodbye!");
    }

    private static RoomCategory askCategoryNullable() {
        System.out.print("Room category (STANDARD, DELUXE, SUITE or leave empty for any): ");
        String s = sc.nextLine().trim();
        if (s.isEmpty()) return null;
        try { return RoomCategory.valueOf(s.toUpperCase(Locale.ROOT)); }
        catch (Exception e) { System.out.println("Invalid category. Using any."); return null; }
    }

    private static LocalDate askDate(String prompt) {
        while (true) {
            System.out.print(prompt);
            String s = sc.nextLine().trim();
            try { return LocalDate.parse(s, DF); }
            catch (Exception e) { System.out.println("Bad date format. Use YYYY-MM-DD."); }
        }
    }

    private static boolean validateRange(LocalDate from, LocalDate to) {
        if (!to.isAfter(from)) { System.out.println("Check-out must be after check-in."); return false; }
        return true;
    }

    private static boolean askYesNo(String prompt) {
        System.out.print(prompt);
        String s = sc.nextLine().trim().toLowerCase(Locale.ROOT);
        return s.startsWith("y");
    }
}
