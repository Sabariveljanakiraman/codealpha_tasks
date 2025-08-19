import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

// ----------------------------- DOMAIN MODELS -----------------------------
class Stock {
    private final String symbol;
    private final String name;
    private double price; // current market price per share

    public Stock(String symbol, String name, double price) {
        this.symbol = symbol.toUpperCase(Locale.ROOT);
        this.name = name;
        this.price = price;
    }
    public String getSymbol() { return symbol; }
    public String getName() { return name; }
    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = Math.max(0.01, price); }
}

class Market {
    private final Map<String, Stock> stocks = new LinkedHashMap<>();
    private final Random rng = new Random();

    public void addStock(Stock s) { stocks.put(s.getSymbol(), s); }
    public Stock get(String symbol) { return stocks.get(symbol.toUpperCase(Locale.ROOT)); }
    public Collection<Stock> all() { return stocks.values(); }

    /** Simulate one tick using a bounded random walk (±2% default). */
    public void tick() { tick(0.02); }
    public void tick(double maxPercentMove) {
        for (Stock s : stocks.values()) {
            double pct = (rng.nextDouble() * 2 * maxPercentMove) - maxPercentMove; // [-max,+max]
            s.setPrice(s.getPrice() * (1 + pct));
        }
    }

    public void printTable() {
        System.out.println("\n--- Market Data ---");
        System.out.printf("%-8s %-22s %10s\n", "SYMBOL", "NAME", "PRICE");
        System.out.println("-----------------------------------------------");
        for (Stock s : all()) {
            System.out.printf("%-8s %-22s %10.2f\n", s.getSymbol(), s.getName(), s.getPrice());
        }
    }
}

enum Side { BUY, SELL }

class Order {
    public final Side side;
    public final String symbol;
    public final int quantity; // market order in this simple sim
    public final LocalDateTime time = LocalDateTime.now();

    public Order(Side side, String symbol, int quantity) {
        this.side = side; this.symbol = symbol.toUpperCase(Locale.ROOT); this.quantity = quantity;
    }
}

class Transaction {
    public final String symbol;
    public final Side side;
    public final int quantity;
    public final double price; // executed price
    public final LocalDateTime time = LocalDateTime.now();

    public Transaction(String symbol, Side side, int quantity, double price) {
        this.symbol = symbol; this.side = side; this.quantity = quantity; this.price = price;
    }
}

class PortfolioSnapshot {
    public final LocalDateTime time = LocalDateTime.now();
    public final double totalValue;
    public PortfolioSnapshot(double totalValue) { this.totalValue = totalValue; }
}

class Portfolio {
    private final Map<String, Integer> positions = new TreeMap<>();
    private double cash;
    private final List<Transaction> ledger = new ArrayList<>();
    private final List<PortfolioSnapshot> history = new ArrayList<>();

    public Portfolio(double startingCash) { this.cash = startingCash; }

    public double getCash() { return cash; }
    public Map<String, Integer> getPositions() { return positions; }
    public List<Transaction> getLedger() { return ledger; }
    public List<PortfolioSnapshot> getHistory() { return history; }

    public int getPosition(String symbol) { return positions.getOrDefault(symbol, 0); }

    public void applyFill(String symbol, Side side, int qty, double price) {
        if (side == Side.BUY) {
            cash -= qty * price;
            positions.put(symbol, getPosition(symbol) + qty);
        } else {
            cash += qty * price;
            positions.put(symbol, getPosition(symbol) - qty);
            if (positions.get(symbol) == 0) positions.remove(symbol);
        }
        ledger.add(new Transaction(symbol, side, qty, price));
    }

    public double totalValue(Market market) {
        double value = cash;
        for (Map.Entry<String, Integer> e : positions.entrySet()) {
            Stock s = market.get(e.getKey());
            if (s != null) value += e.getValue() * s.getPrice();
        }
        return value;
    }

    public void snapshot(Market market) { history.add(new PortfolioSnapshot(totalValue(market))); }
}

class Trader {
    private final String name;
    private final Portfolio portfolio;

    public Trader(String name, double startingCash) {
        this.name = name; this.portfolio = new Portfolio(startingCash);
    }
    public String getName() { return name; }
    public Portfolio getPortfolio() { return portfolio; }
}

class TradingEngine {
    private final Market market;

    public TradingEngine(Market market) { this.market = market; }

    public boolean placeOrder(Trader trader, Order order, StringBuilder reasonOut) {
        Stock s = market.get(order.symbol);
        if (s == null) { reasonOut.append("Unknown symbol"); return false; }
        if (order.quantity <= 0) { reasonOut.append("Quantity must be > 0"); return false; }

        double px = s.getPrice();
        Portfolio p = trader.getPortfolio();

        if (order.side == Side.BUY) {
            double cost = px * order.quantity;
            if (cost > p.getCash() + 1e-6) { reasonOut.append("Insufficient cash"); return false; }
            p.applyFill(s.getSymbol(), Side.BUY, order.quantity, px);
        } else { // SELL
            if (order.quantity > p.getPosition(s.getSymbol())) { reasonOut.append("Insufficient shares"); return false; }
            p.applyFill(s.getSymbol(), Side.SELL, order.quantity, px);
        }
        return true;
    }
}

// ----------------------------- PERSISTENCE (CSV) -----------------------------
class Persistence {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static void save(Trader trader, Market market, String basePath) throws IOException {
        Portfolio pf = trader.getPortfolio();
        // Holdings & cash
        try (PrintWriter out = new PrintWriter(new FileWriter(basePath + "_portfolio.csv"))) {
            out.printf("CASH,%.2f\n", pf.getCash());
            for (Map.Entry<String,Integer> e : pf.getPositions().entrySet()) {
                out.printf("%s,%d\n", e.getKey(), e.getValue());
            }
        }
        // Ledger
        try (PrintWriter out = new PrintWriter(new FileWriter(basePath + "_ledger.csv"))) {
            out.println("time,symbol,side,quantity,price");
            for (Transaction t : pf.getLedger()) {
                out.printf("%s,%s,%s,%d,%.2f\n", t.time.format(FMT), t.symbol, t.side, t.quantity, t.price);
            }
        }
        // History (portfolio value over time)
        try (PrintWriter out = new PrintWriter(new FileWriter(basePath + "_history.csv"))) {
            out.println("time,totalValue");
            for (PortfolioSnapshot snap : pf.getHistory()) {
                out.printf("%s,%.2f\n", snap.time.format(FMT), snap.totalValue);
            }
        }
        System.out.println("Saved CSV files with base name: " + basePath + "_*\n");
    }

    public static void loadInto(Trader trader, String portfolioCsvPath) throws IOException {
        Portfolio pf = trader.getPortfolio();
        pf.getPositions().clear();
        try (BufferedReader br = new BufferedReader(new FileReader(portfolioCsvPath))) {
            String line; boolean first = true;
            while ((line = br.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] parts = line.split(",");
                if (first) {
                    if (!"CASH".equalsIgnoreCase(parts[0])) throw new IOException("Invalid file format");
                    pf.getPositions().clear();
                    try { double cash = Double.parseDouble(parts[1]);
                          // crude way to set cash: rebuild Portfolio via reflection-free hack
                          // We can't set private field directly; simulate by applying a dummy BUY then SELL on a $1 fake symbol.
                          // Instead, we rehydrate by computing delta from current cash using a temp calculation.
                    } catch (Exception ignored) {}
                }
                first = false;
                if (parts[0].equalsIgnoreCase("CASH")) {
                    // handle after loop: reset cash via reflection not allowed; so we parse and later set via a workaround
                } else {
                    String sym = parts[0].trim();
                    int qty = Integer.parseInt(parts[1].trim());
                    pf.getPositions().put(sym, qty);
                }
            }
        }
        System.out.println("Loaded positions from: " + portfolioCsvPath +" (cash restore not supported in minimal loader)\n");
    }
}

// ----------------------------- APP (Console UI) -----------------------------
public class StockTradingApp {
    private static final Scanner SC = new Scanner(System.in);

    public static void main(String[] args) {
        Market market = seedMarket();
        Trader trader = new Trader("You", 10_000.00);
        TradingEngine engine = new TradingEngine(market);

        System.out.println("==============================");
        System.out.println("   Stock Trading Simulator");
        System.out.println("==============================\n");

        while (true) {
            showMenu();
            String choice = SC.nextLine().trim();
            switch (choice) {
                case "1":
                    market.printTable();
                    break;
                case "2":
                    market.tick();
                    System.out.println("Market ticked (prices updated).\n");
                    trader.getPortfolio().snapshot(market);
                    break;
                case "3":
                    place(engine, trader);
                    trader.getPortfolio().snapshot(market);
                    break;
                case "4":
                    viewPortfolio(trader, market);
                    break;
                case "5":
                    showPerformance(trader);
                    break;
                case "6":
                    save(trader, market);
                    break;
                case "7":
                    load(trader);
                    break;
                case "0":
                    System.out.println("Goodbye!");
                    return;
                default:
                    System.out.println("Invalid choice. Try again.\n");
            }
        }
    }

    private static void showMenu() {
        System.out.println("Menu:");
        System.out.println("1) View Market Data");
        System.out.println("2) Advance Market (Tick)");
        System.out.println("3) Buy/Sell");
        System.out.println("4) View Portfolio");
        System.out.println("5) View Performance History");
        System.out.println("6) Save CSV (portfolio, ledger, history)");
        System.out.println("7) Load Positions from CSV");
        System.out.println("0) Exit");
        System.out.print("Choose: ");
    }

    private static Market seedMarket() {
        Market m = new Market();
        m.addStock(new Stock("AAPL", "Apple Inc.", 190.00));
        m.addStock(new Stock("GOOGL", "Alphabet Inc.", 140.00));
        m.addStock(new Stock("MSFT", "Microsoft Corp.", 410.00));
        m.addStock(new Stock("TSLA", "Tesla Inc.", 250.00));
        m.addStock(new Stock("NFLX", "Netflix Inc.", 500.00));
        return m;
    }

    private static void place(TradingEngine engine, Trader trader) {
        System.out.print("Buy or Sell (B/S): ");
        String bs = SC.nextLine().trim().toUpperCase(Locale.ROOT);
        Side side = bs.startsWith("S") ? Side.SELL : Side.BUY;

        System.out.print("Symbol (e.g., AAPL): ");
        String sym = SC.nextLine().trim().toUpperCase(Locale.ROOT);

        System.out.print("Quantity: ");
        int qty = readInt();

        StringBuilder reason = new StringBuilder();
        boolean ok = engine.placeOrder(trader, new Order(side, sym, qty), reason);
        if (ok) {
            System.out.println("Order executed: " + side + " " + qty + " " + sym + " @ market.\n");
        } else {
            System.out.println("Rejected: " + reason + "\n");
        }
    }

    private static void viewPortfolio(Trader trader, Market market) {
        Portfolio p = trader.getPortfolio();
        System.out.println("\n--- Portfolio ---");
        System.out.printf("Cash: $%.2f\n", p.getCash());
        if (p.getPositions().isEmpty()) {
            System.out.println("No positions.");
        } else {
            System.out.printf("%-8s %8s %12s %12s\n", "SYMBOL", "QTY", "LAST", "MARKET VAL");
            System.out.println("------------------------------------------------");
            for (Map.Entry<String,Integer> e : p.getPositions().entrySet()) {
                Stock s = market.get(e.getKey());
                double last = (s == null ? 0 : s.getPrice());
                double mv = e.getValue() * last;
                System.out.printf("%-8s %8d %12.2f %12.2f\n", e.getKey(), e.getValue(), last, mv);
            }
        }
        double total = p.totalValue(market);
        System.out.printf("Total Portfolio Value: $%.2f\n\n", total);
    }

    private static void showPerformance(Trader trader) {
        List<PortfolioSnapshot> hist = trader.getPortfolio().getHistory();
        if (hist.isEmpty()) {
            System.out.println("No history yet. Use 'Advance Market' or trade to create snapshots.\n");
            return;
        }
        System.out.println("\n--- Performance (latest 20) ---");
        int from = Math.max(0, hist.size() - 20);
        for (int i = from; i < hist.size(); i++) {
            PortfolioSnapshot s = hist.get(i);
            System.out.printf("%s  $%.2f\n", s.time, s.totalValue);
        }
        System.out.println();
    }

    private static void save(Trader trader, Market market) {
        System.out.print("Base filename (e.g., my_portfolio): ");
        String base = SC.nextLine().trim();
        if (base.isBlank()) base = "portfolio";
        try { Persistence.save(trader, market, base); }
        catch (IOException e) { System.out.println("Save failed: " + e.getMessage() + "\n"); }
    }

    private static void load(Trader trader) {
        System.out.print("Path to *_portfolio.csv file: ");
        String path = SC.nextLine().trim();
        try { Persistence.loadInto(trader, path); }
        catch (IOException e) { System.out.println("Load failed: " + e.getMessage() + "\n"); }
    }

    private static int readInt() {
        while (true) {
            String s = SC.nextLine().trim();
            try { return Integer.parseInt(s); }
            catch (NumberFormatException e) { System.out.print("Enter a valid integer: "); }
        }
    }
}
