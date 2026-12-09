import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Date;
import javax.swing.JLabel;

class DBConfig {
    static final String SERVER_URL = System.getenv().getOrDefault("DB_SERVER_URL",
            "jdbc:mysql://localhost:3306/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul&characterEncoding=UTF-8");
    static final String URL = System.getenv().getOrDefault("DB_URL",
            "jdbc:mysql://localhost:3306/school_cafeteria?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul&characterEncoding=UTF-8");
    static final String USER = System.getenv().getOrDefault("DB_USER", "root");
    static final String PASSWORD = System.getenv().getOrDefault("DB_PASSWORD", "1234");

    static Connection getServerConnection() throws SQLException {
        return DriverManager.getConnection(SERVER_URL, USER, PASSWORD);
    }

    static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USER, PASSWORD);
    }
}

class MenuItemInfo {
    int id;
    String name;
    String category;
    int price;
    int cookingTime;

    public MenuItemInfo(int id, String name, String category, int price, int cookingTime) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.price = price;
        this.cookingTime = cookingTime;
    }

    @Override
    public String toString() {
        return String.format("[%s] %s - %,d원 (조리 %d분)", category, name, price, cookingTime);
    }
}

class CafeteriaData {
    int id;
    String name;
    int congestionWeight;          // 혼잡 가중치
    int currentWaitingCount = 0;   // 현재 조리 대기 건수
    double avgCookingMinutes = 5.0;// 평균 조리시간(분)
    List<MenuItemInfo> menus = new ArrayList<>();

    JLabel lblStatus;
    JLabel lblWait;
    JLabel lblTime;

    public CafeteriaData(int id, String name, int congestionWeight) {
        this.id = id;
        this.name = name;
        this.congestionWeight = congestionWeight;
    }

    public void addMenu(MenuItemInfo m) {
        menus.add(m);
    }

    // 스냅샷(더미 또는 실제 DB 데이터)을 받아 식당 상태 갱신
    public void updateMetrics(QueueSnapshot snap) {
        this.currentWaitingCount = snap.waitingCount;
        if (snap.avgCookingMinutes > 0) {
            this.avgCookingMinutes = snap.avgCookingMinutes;
        } else {
            this.avgCookingMinutes = getDefaultMenuAvgCookingTime();
        }
    }

    public double getDefaultMenuAvgCookingTime() {
        if (menus.isEmpty()) return 5.0;
        double sum = 0;
        for (MenuItemInfo m : menus) {
            sum += m.cookingTime;
        }
        return sum / menus.size();
    }

    // 핵심 복잡도 계산식: (현재 조리 대기 건수 × 평균 조리시간) + 혼잡 가중치
    public int getEstimatedMinutes() {
        double raw = (currentWaitingCount * avgCookingMinutes) + congestionWeight;
        return (int) Math.round(raw);
    }

    public String getCongestionText() {
        int mins = getEstimatedMinutes();
        if (mins < 10) return "여유 (<10분)";
        if (mins < 20) return "보통 (10~20분)";
        return "혼잡 (20분 이상)";
    }

    // UI 표시용 상세 산출 근거 텍스트
    public String getFormulaDetailText() {
        return String.format("대기 %d건 × 평균 %.1f분 + 가중치 %d분",
                currentWaitingCount, avgCookingMinutes, congestionWeight);
    }

    @Override
    public String toString() {
        return name;
    }
}

class QueueSnapshot {
    int calledNumber;
    int waitingCount;
    double avgCookingMinutes;

    QueueSnapshot(int calledNumber, int waitingCount, double avgCookingMinutes) {
        this.calledNumber = calledNumber;
        this.waitingCount = waitingCount;
        this.avgCookingMinutes = avgCookingMinutes;
    }
}

class OrderSummary {
    int orderId;
    int cafeteriaId;
    int ticketNumber;
    String menuSummary;
    int totalAmount;
    String paymentMethod;
    String status;
    String createdAt;
    double orderAvgCookingMinutes;
    boolean isDummy;

    public OrderSummary(int orderId, int cafeteriaId, int ticketNumber, String menuSummary, int totalAmount,
                        String paymentMethod, String status, String createdAt,
                        double orderAvgCookingMinutes, boolean isDummy) {
        this.orderId = orderId;
        this.cafeteriaId = cafeteriaId;
        this.ticketNumber = ticketNumber;
        this.menuSummary = menuSummary;
        this.totalAmount = totalAmount;
        this.paymentMethod = paymentMethod;
        this.status = status;
        this.createdAt = createdAt;
        this.orderAvgCookingMinutes = orderAvgCookingMinutes;
        this.isDummy = isDummy;
    }
}

class CafeteriaRepository {
    private static boolean offlineMode = false;
    private static boolean schemaInitialized = false;
    private static String lastDbError = "";

    private static final List<CafeteriaData> MEMORY_CAFETERIAS = new ArrayList<>();
    private static final List<OrderSummary> MEMORY_ORDERS = new ArrayList<>();
    private static int memoryOrderSeq = 1;
    private static int memoryTicketSeq = 101;
    private static int memoryMenuSeq = 100;
    private static final Random RANDOM = new Random();
    private static long lastDummyTick = 0L;

    static {
        initMemoryData();
        seedInitialDummyOrders();
        ensureDatabaseReady();
    }

    private static synchronized void initMemoryData() {
        if (!MEMORY_CAFETERIAS.isEmpty()) return;

        CafeteriaData studentHall = new CafeteriaData(1, "학생회관 식당", 3);
        studentHall.addMenu(new MenuItemInfo(1, "김치찌개", "한식", 8000, 5));
        studentHall.addMenu(new MenuItemInfo(2, "된장찌개", "한식", 7000, 5));
        studentHall.addMenu(new MenuItemInfo(3, "비빔밥", "한식", 9000, 6));
        studentHall.addMenu(new MenuItemInfo(4, "파스타", "양식", 12000, 8));
        studentHall.addMenu(new MenuItemInfo(5, "돈까스", "양식", 10000, 7));
        studentHall.addMenu(new MenuItemInfo(6, "라면", "면류", 4000, 4));
        studentHall.addMenu(new MenuItemInfo(7, "우동", "면류", 6000, 5));

        CafeteriaData orangeHall = new CafeteriaData(2, "오렌지 식당", 0);
        orangeHall.addMenu(new MenuItemInfo(8, "소고기된장찌개", "한식", 6500, 5));
        orangeHall.addMenu(new MenuItemInfo(9, "까르보나라 파스타", "양식", 8500, 7));
        orangeHall.addMenu(new MenuItemInfo(10, "규동(소고기덮밥)", "일식", 7500, 5));
        orangeHall.addMenu(new MenuItemInfo(11, "짜장면", "면류", 7000, 6));

        CafeteriaData teacherHall = new CafeteriaData(3, "교직원 식당", 1);
        teacherHall.addMenu(new MenuItemInfo(12, "교직원 정식(김치찌개·제육볶음·계란말이·샐러드)", "정식", 7500, 6));
        teacherHall.addMenu(new MenuItemInfo(13, "뚝배기불고기", "한식", 7500, 5));
        teacherHall.addMenu(new MenuItemInfo(14, "모듬초밥세트", "일식", 9000, 6));

        MEMORY_CAFETERIAS.add(studentHall);
        MEMORY_CAFETERIAS.add(orangeHall);
        MEMORY_CAFETERIAS.add(teacherHall);
    }

    // 가상 더미 데이터 초기화: 실행 직후에도 실시간 혼잡도/대기시간이 현실적으로 계산되도록 구성
    private static synchronized void seedInitialDummyOrders() {
        if (!MEMORY_ORDERS.isEmpty()) return;
        String now = new SimpleDateFormat("HH:mm:ss").format(new Date());

        // 학생회관(1): 혼잡 상태 시뮬레이션 (대기 3건, 평균 ~6.3분 + 가중치 3분 = 약 22분)
        MEMORY_ORDERS.add(new OrderSummary(memoryOrderSeq++, 1, memoryTicketSeq++, "김치찌개 x1 (가상대기)", 8000, "카드결제", "WAITING", now, 5.0, true));
        MEMORY_ORDERS.add(new OrderSummary(memoryOrderSeq++, 1, memoryTicketSeq++, "파스타 x1 (가상대기)", 12000, "간편결제", "WAITING", now, 8.0, true));
        MEMORY_ORDERS.add(new OrderSummary(memoryOrderSeq++, 1, memoryTicketSeq++, "비빔밥 x1 (가상대기)", 9000, "카드결제", "WAITING", now, 6.0, true));

        // 오렌지 식당(2): 보통 상태 시뮬레이션 (대기 2건, 평균 6.0분 + 가중치 0분 = 12분)
        MEMORY_ORDERS.add(new OrderSummary(memoryOrderSeq++, 2, memoryTicketSeq++, "소고기된장찌개 x1 (가상대기)", 6500, "간편결제", "WAITING", now, 5.0, true));
        MEMORY_ORDERS.add(new OrderSummary(memoryOrderSeq++, 2, memoryTicketSeq++, "까르보나라 파스타 x1 (가상대기)", 8500, "카드결제", "WAITING", now, 7.0, true));

        // 교직원 식당(3): 여유 상태 시뮬레이션 (대기 1건, 평균 6.0분 + 가중치 1분 = 7분)
        MEMORY_ORDERS.add(new OrderSummary(memoryOrderSeq++, 3, memoryTicketSeq++, "교직원 정식 x1 (가상대기)", 7500, "카드결제", "WAITING", now, 6.0, true));
    }

    // 가상 더미 데이터 실시간 변동 시뮬레이터 (6초마다 가상 손님 유입/배식 완료 반영)
    private static synchronized void simulateDummyTrafficIfNeeded() {
        if (!offlineMode) return;
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastDummyTick < 6000) return;
        lastDummyTick = nowMs;

        CafeteriaData targetCaf = MEMORY_CAFETERIAS.get(RANDOM.nextInt(MEMORY_CAFETERIAS.size()));
        List<OrderSummary> dummyWaiting = new ArrayList<>();
        for (OrderSummary o : MEMORY_ORDERS) {
            if (o.cafeteriaId == targetCaf.id && o.isDummy && "WAITING".equals(o.status)) {
                dummyWaiting.add(o);
            }
        }

        // 가상 주문이 너무 많으면 하나 완료 처리, 적으면 새 가상 주문 추가
        if (dummyWaiting.size() >= 4 || (dummyWaiting.size() > 1 && RANDOM.nextBoolean())) {
            dummyWaiting.get(0).status = "COMPLETED";
        } else if (!targetCaf.menus.isEmpty()) {
            MenuItemInfo m = targetCaf.menus.get(RANDOM.nextInt(targetCaf.menus.size()));
            String timeStr = new SimpleDateFormat("HH:mm:ss").format(new Date());
            MEMORY_ORDERS.add(new OrderSummary(
                    memoryOrderSeq++, targetCaf.id, memoryTicketSeq++,
                    m.name + " x1 (가상대기)", m.price, "간편결제", "WAITING", timeStr, m.cookingTime, true
            ));
        }
    }

    public static synchronized void ensureDatabaseReady() {
        if (schemaInitialized) return;
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            try (Connection serverCon = DBConfig.getServerConnection();
                 Statement st = serverCon.createStatement()) {
                st.executeUpdate("CREATE DATABASE IF NOT EXISTS school_cafeteria DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            }

            try (Connection con = DBConfig.getConnection();
                 Statement st = con.createStatement()) {

                st.executeUpdate("CREATE TABLE IF NOT EXISTS cafeteria (" +
                        "cafeteria_id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "cafeteria_name VARCHAR(50) NOT NULL UNIQUE)");

                st.executeUpdate("CREATE TABLE IF NOT EXISTS menu_category (" +
                        "category_id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "category_name VARCHAR(30) NOT NULL UNIQUE)");

                st.executeUpdate("CREATE TABLE IF NOT EXISTS menu_item (" +
                        "menu_id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "cafeteria_id INT NOT NULL, " +
                        "category_id INT NOT NULL, " +
                        "menu_name VARCHAR(100) NOT NULL, " +
                        "price INT NOT NULL, " +
                        "cooking_minutes INT NOT NULL DEFAULT 5, " +
                        "is_active TINYINT(1) NOT NULL DEFAULT 1, " +
                        "FOREIGN KEY (cafeteria_id) REFERENCES cafeteria(cafeteria_id), " +
                        "FOREIGN KEY (category_id) REFERENCES menu_category(category_id))");

                st.executeUpdate("CREATE TABLE IF NOT EXISTS food_order (" +
                        "order_id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "cafeteria_id INT NOT NULL, " +
                        "ticket_number INT NOT NULL DEFAULT 101, " +
                        "total_amount INT NOT NULL, " +
                        "payment_method VARCHAR(60) NOT NULL, " +
                        "order_status ENUM('WAITING', 'CALLED', 'COMPLETED') NOT NULL DEFAULT 'WAITING', " +
                        "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, " +
                        "called_at TIMESTAMP NULL DEFAULT NULL, " +
                        "FOREIGN KEY (cafeteria_id) REFERENCES cafeteria(cafeteria_id))");

                st.executeUpdate("CREATE TABLE IF NOT EXISTS food_order_item (" +
                        "order_item_id INT AUTO_INCREMENT PRIMARY KEY, " +
                        "order_id INT NOT NULL, " +
                        "menu_id INT NOT NULL, " +
                        "quantity INT NOT NULL, " +
                        "unit_price INT NOT NULL, " +
                        "FOREIGN KEY (order_id) REFERENCES food_order(order_id) ON DELETE CASCADE, " +
                        "FOREIGN KEY (menu_id) REFERENCES menu_item(menu_id))");

                st.executeUpdate("CREATE OR REPLACE VIEW menu_view AS " +
                        "SELECT m.menu_id, m.cafeteria_id, m.menu_name, c.category_name, " +
                        "m.price, m.cooking_minutes, m.is_active " +
                        "FROM menu_item m JOIN menu_category c ON m.category_id = c.category_id");

                st.executeUpdate("DROP TRIGGER IF EXISTS trg_food_order_ticket");
                st.executeUpdate("CREATE TRIGGER trg_food_order_ticket BEFORE INSERT ON food_order FOR EACH ROW " +
                        "BEGIN " +
                        "  DECLARE next_ticket INT; " +
                        "  SELECT COALESCE(MAX(ticket_number), 100) + 1 INTO next_ticket " +
                        "  FROM food_order WHERE cafeteria_id = NEW.cafeteria_id AND DATE(created_at) = CURDATE(); " +
                        "  SET NEW.ticket_number = next_ticket; " +
                        "END");

                try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM cafeteria")) {
                    if (rs.next() && rs.getInt(1) == 0) {
                        seedInitialDatabaseData(con);
                    }
                }
            }

            offlineMode = false;
            schemaInitialized = true;
            lastDbError = "";
        } catch (Exception e) {
            offlineMode = true;
            lastDbError = e.getMessage();
        }
    }

    private static void seedInitialDatabaseData(Connection con) throws SQLException {
        String[] cafNames = {"학생회관 식당", "오렌지 식당", "교직원 식당"};
        Map<String, Integer> cafIds = new HashMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO cafeteria(cafeteria_name) VALUES(?)", Statement.RETURN_GENERATED_KEYS)) {
            for (String name : cafNames) {
                ps.setString(1, name);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) cafIds.put(name, rs.getInt(1));
                }
            }
        }

        String[] cats = {"한식", "양식", "일식", "면류", "정식"};
        Map<String, Integer> catIds = new HashMap<>();
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO menu_category(category_name) VALUES(?)", Statement.RETURN_GENERATED_KEYS)) {
            for (String cat : cats) {
                ps.setString(1, cat);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) catIds.put(cat, rs.getInt(1));
                }
            }
        }

        Object[][] items = {
                {"학생회관 식당", "한식", "김치찌개", 8000, 5},
                {"학생회관 식당", "한식", "된장찌개", 7000, 5},
                {"학생회관 식당", "한식", "비빔밥", 9000, 6},
                {"학생회관 식당", "양식", "파스타", 12000, 8},
                {"학생회관 식당", "양식", "돈까스", 10000, 7},
                {"학생회관 식당", "면류", "라면", 4000, 4},
                {"학생회관 식당", "면류", "우동", 6000, 5},
                {"오렌지 식당", "한식", "소고기된장찌개", 6500, 5},
                {"오렌지 식당", "양식", "까르보나라 파스타", 8500, 7},
                {"오렌지 식당", "일식", "규동(소고기덮밥)", 7500, 5},
                {"오렌지 식당", "면류", "짜장면", 7000, 6},
                {"교직원 식당", "정식", "교직원 정식(김치찌개·제육볶음·계란말이·샐러드)", 7500, 6},
                {"교직원 식당", "한식", "뚝배기불고기", 7500, 5},
                {"교직원 식당", "일식", "모듬초밥세트", 9000, 6}
        };

        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO menu_item(cafeteria_id, category_id, menu_name, price, cooking_minutes) VALUES(?,?,?,?,?)")) {
            for (Object[] row : items) {
                ps.setInt(1, cafIds.get((String) row[0]));
                ps.setInt(2, catIds.get((String) row[1]));
                ps.setString(3, (String) row[2]);
                ps.setInt(4, (Integer) row[3]);
                ps.setInt(5, (Integer) row[4]);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    public boolean isOfflineMode() {
        return offlineMode;
    }

    public String getLastDbError() {
        return lastDbError;
    }

    public List<CafeteriaData> getCafeterias() {
        if (offlineMode && !schemaInitialized) {
            ensureDatabaseReady();
        }

        if (!offlineMode) {
            try {
                List<CafeteriaData> result = new ArrayList<>();
                String sql = "SELECT cafeteria_id, cafeteria_name FROM cafeteria ORDER BY cafeteria_id";
                try (Connection con = DBConfig.getConnection();
                     PreparedStatement ps = con.prepareStatement(sql);
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int id = rs.getInt(1);
                        String name = rs.getString(2);
                        int weight = name.contains("학생회관") ? 3 : (name.contains("교직원") ? 1 : 0);
                        result.add(new CafeteriaData(id, name, weight));
                    }
                }

                String menuSql = "SELECT menu_id, cafeteria_id, menu_name, category_name, price, cooking_minutes " +
                        "FROM menu_view WHERE is_active=1 ORDER BY category_name, menu_id";
                try (Connection con = DBConfig.getConnection();
                     PreparedStatement ps = con.prepareStatement(menuSql);
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int cafId = rs.getInt("cafeteria_id");
                        for (CafeteriaData c : result) {
                            if (c.id == cafId) {
                                c.addMenu(new MenuItemInfo(
                                        rs.getInt("menu_id"),
                                        rs.getString("menu_name"),
                                        rs.getString("category_name"),
                                        rs.getInt("price"),
                                        rs.getInt("cooking_minutes")
                                ));
                            }
                        }
                    }
                }
                if (!result.isEmpty()) return result;
            } catch (Exception e) {
                offlineMode = true;
                lastDbError = e.getMessage();
            }
        }
        return cloneMemoryCafeterias();
    }

    private synchronized List<CafeteriaData> cloneMemoryCafeterias() {
        List<CafeteriaData> copy = new ArrayList<>();
        for (CafeteriaData orig : MEMORY_CAFETERIAS) {
            CafeteriaData c = new CafeteriaData(orig.id, orig.name, orig.congestionWeight);
            c.menus.addAll(orig.menus);
            copy.add(c);
        }
        return copy;
    }

    public int createOrder(CafeteriaData cafeteria, Map<MenuItemInfo, Integer> cartItems, int total, String method) throws SQLException {
        if (offlineMode) {
            return createMemoryOrder(cafeteria, cartItems, total, method);
        }

        String orderSql = "INSERT INTO food_order(cafeteria_id, total_amount, payment_method, order_status) VALUES(?,?,?,'WAITING')";
        try (Connection con = DBConfig.getConnection()) {
            con.setAutoCommit(false);
            try {
                int orderId;
                try (PreparedStatement ps = con.prepareStatement(orderSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, cafeteria.id);
                    ps.setInt(2, total);
                    ps.setString(3, method);
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        rs.next();
                        orderId = rs.getInt(1);
                    }
                }

                try (PreparedStatement itemPs = con.prepareStatement(
                        "INSERT INTO food_order_item(order_id, menu_id, quantity, unit_price) VALUES(?,?,?,?)")) {
                    for (Map.Entry<MenuItemInfo, Integer> entry : cartItems.entrySet()) {
                        MenuItemInfo m = entry.getKey();
                        int qty = entry.getValue();
                        itemPs.setInt(1, orderId);
                        itemPs.setInt(2, m.id);
                        itemPs.setInt(3, qty);
                        itemPs.setInt(4, m.price);
                        itemPs.addBatch();
                    }
                    itemPs.executeBatch();
                }

                int ticketNumber;
                try (PreparedStatement ticketQuery = con.prepareStatement(
                        "SELECT ticket_number FROM food_order WHERE order_id=?")) {
                    ticketQuery.setInt(1, orderId);
                    try (ResultSet rs = ticketQuery.executeQuery()) {
                        if (!rs.next()) throw new SQLException("발급된 대기번호를 확인할 수 없습니다.");
                        ticketNumber = rs.getInt(1);
                    }
                }
                con.commit();
                return ticketNumber;
            } catch (SQLException ex) {
                con.rollback();
                throw ex;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    private synchronized int createMemoryOrder(CafeteriaData cafeteria, Map<MenuItemInfo, Integer> cartItems, int total, String method) {
        int orderId = memoryOrderSeq++;
        int ticketNo = memoryTicketSeq++;
        List<String> itemTexts = new ArrayList<>();
        double cookSum = 0;
        int cookCount = 0;

        for (Map.Entry<MenuItemInfo, Integer> e : cartItems.entrySet()) {
            MenuItemInfo m = e.getKey();
            int qty = e.getValue();
            itemTexts.add(m.name + " x" + qty);
            cookSum += (m.cookingTime * qty);
            cookCount += qty;
        }
        String summary = itemTexts.isEmpty() ? "메뉴 정보 없음" : String.join(", ", itemTexts);
        double avgCook = (cookCount > 0) ? (cookSum / cookCount) : cafeteria.getDefaultMenuAvgCookingTime();
        String timeStr = new SimpleDateFormat("HH:mm:ss").format(new Date());

        MEMORY_ORDERS.add(new OrderSummary(orderId, cafeteria.id, ticketNo, summary, total, method, "WAITING", timeStr, avgCook, false));
        return ticketNo;
    }

    public Integer callNext(int cafeteriaId) throws SQLException {
        if (offlineMode) {
            return callNextMemory(cafeteriaId);
        }

        try (Connection con = DBConfig.getConnection()) {
            con.setAutoCommit(false);
            try {
                int orderId = -1;
                int ticket = -1;
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT order_id, ticket_number FROM food_order WHERE cafeteria_id=? AND order_status='WAITING' ORDER BY order_id LIMIT 1 FOR UPDATE")) {
                    ps.setInt(1, cafeteriaId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            orderId = rs.getInt("order_id");
                            ticket = rs.getInt("ticket_number");
                        }
                    }
                }
                if (orderId < 0) {
                    con.commit();
                    return null;
                }
                try (PreparedStatement update = con.prepareStatement(
                        "UPDATE food_order SET order_status='CALLED', called_at=CURRENT_TIMESTAMP WHERE order_id=?")) {
                    update.setInt(1, orderId);
                    update.executeUpdate();
                }
                con.commit();
                return ticket;
            } catch (SQLException ex) {
                con.rollback();
                throw ex;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    private synchronized Integer callNextMemory(int cafeteriaId) {
        for (OrderSummary o : MEMORY_ORDERS) {
            if (o.cafeteriaId == cafeteriaId && "WAITING".equals(o.status)) {
                o.status = "CALLED";
                return o.ticketNumber;
            }
        }
        return null;
    }

    public void completeOrder(int orderId) throws SQLException {
        if (offlineMode) {
            synchronized (CafeteriaRepository.class) {
                for (OrderSummary o : MEMORY_ORDERS) {
                    if (o.orderId == orderId) {
                        o.status = "COMPLETED";
                        break;
                    }
                }
            }
            return;
        }

        String sql = "UPDATE food_order SET order_status='COMPLETED' WHERE order_id=?";
        try (Connection con = DBConfig.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, orderId);
            ps.executeUpdate();
        }
    }

    public List<OrderSummary> getActiveOrders(int cafeteriaId) throws SQLException {
        if (offlineMode) {
            simulateDummyTrafficIfNeeded();
            return getActiveMemoryOrders(cafeteriaId);
        }

        List<OrderSummary> list = new ArrayList<>();
        String sql = "SELECT o.order_id, o.cafeteria_id, o.ticket_number, o.total_amount, o.payment_method, o.order_status, " +
                "DATE_FORMAT(o.created_at, '%H:%i:%s') AS order_time, " +
                "COALESCE(AVG(m.cooking_minutes), 5.0) AS avg_cook, " +
                "GROUP_CONCAT(CONCAT(m.menu_name, ' x', oi.quantity) SEPARATOR ', ') AS items " +
                "FROM food_order o " +
                "LEFT JOIN food_order_item oi ON o.order_id = oi.order_id " +
                "LEFT JOIN menu_item m ON oi.menu_id = m.menu_id " +
                "WHERE o.cafeteria_id = ? AND o.order_status IN ('WAITING', 'CALLED') " +
                "GROUP BY o.order_id " +
                "ORDER BY FIELD(o.order_status, 'CALLED', 'WAITING'), o.order_id ASC";
        try (Connection con = DBConfig.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, cafeteriaId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new OrderSummary(
                            rs.getInt("order_id"),
                            rs.getInt("cafeteria_id"),
                            rs.getInt("ticket_number"),
                            rs.getString("items") == null ? "메뉴 정보 없음" : rs.getString("items"),
                            rs.getInt("total_amount"),
                            rs.getString("payment_method"),
                            rs.getString("order_status"),
                            rs.getString("order_time"),
                            rs.getDouble("avg_cook"),
                            false
                    ));
                }
            }
        }
        return list;
    }

    private synchronized List<OrderSummary> getActiveMemoryOrders(int cafeteriaId) {
        List<OrderSummary> called = new ArrayList<>();
        List<OrderSummary> waiting = new ArrayList<>();
        for (OrderSummary o : MEMORY_ORDERS) {
            if (o.cafeteriaId == cafeteriaId) {
                if ("CALLED".equals(o.status)) called.add(o);
                else if ("WAITING".equals(o.status)) waiting.add(o);
            }
        }
        called.addAll(waiting);
        return called;
    }

    public void addMenu(int cafeteriaId, String category, String name, int price, int cooking) throws SQLException {
        if (offlineMode) {
            synchronized (CafeteriaRepository.class) {
                for (CafeteriaData c : MEMORY_CAFETERIAS) {
                    if (c.id == cafeteriaId) {
                        c.addMenu(new MenuItemInfo(memoryMenuSeq++, name, category, price, cooking));
                        break;
                    }
                }
            }
            return;
        }

        String categorySql = "INSERT INTO menu_category(category_name) VALUES(?) " +
                "ON DUPLICATE KEY UPDATE category_id=LAST_INSERT_ID(category_id)";
        try (Connection con = DBConfig.getConnection()) {
            int categoryId;
            try (PreparedStatement ps = con.prepareStatement(categorySql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, category);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) categoryId = rs.getInt(1);
                    else {
                        try (PreparedStatement find = con.prepareStatement("SELECT category_id FROM menu_category WHERE category_name=?")) {
                            find.setString(1, category);
                            try (ResultSet found = find.executeQuery()) {
                                found.next();
                                categoryId = found.getInt(1);
                            }
                        }
                    }
                }
            }
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO menu_item(cafeteria_id, category_id, menu_name, price, cooking_minutes) VALUES(?,?,?,?,?)")) {
                ps.setInt(1, cafeteriaId);
                ps.setInt(2, categoryId);
                ps.setString(3, name);
                ps.setInt(4, price);
                ps.setInt(5, cooking);
                ps.executeUpdate();
            }
        }
    }

    // 실제 DB 및 가상 더미 데이터 모두 동일한 포맷(대기 건수 + 평균 조리시간)으로 반환
    public QueueSnapshot getQueueSnapshot(int cafeteriaId) throws SQLException {
        if (offlineMode) {
            simulateDummyTrafficIfNeeded();
            return getMemoryQueueSnapshot(cafeteriaId);
        }

        int called = 0, waiting = 0;
        double avgCooking = 0.0;

        try (Connection con = DBConfig.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT COALESCE(MAX(ticket_number), 0) FROM food_order WHERE cafeteria_id=? AND order_status='CALLED'")) {
                ps.setInt(1, cafeteriaId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) called = rs.getInt(1);
                }
            }
            // 현재 조리 대기(WAITING) 건수와 대기 중인 메뉴들의 평균 조리시간 산출
            String waitSql = "SELECT COUNT(DISTINCT o.order_id) AS wait_cnt, " +
                    "COALESCE(SUM(m.cooking_minutes * oi.quantity) / NULLIF(SUM(oi.quantity), 0), 0) AS avg_cook " +
                    "FROM food_order o " +
                    "LEFT JOIN food_order_item oi ON o.order_id = oi.order_id " +
                    "LEFT JOIN menu_item m ON oi.menu_id = m.menu_id " +
                    "WHERE o.cafeteria_id=? AND o.order_status='WAITING'";
            try (PreparedStatement ps = con.prepareStatement(waitSql)) {
                ps.setInt(1, cafeteriaId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        waiting = rs.getInt("wait_cnt");
                        avgCooking = rs.getDouble("avg_cook");
                    }
                }
            }
            // 대기 건수가 0일 경우 해당 식당 메뉴들의 평균 조리시간을 기본값으로 조회
            if (avgCooking <= 0) {
                try (PreparedStatement ps = con.prepareStatement(
                        "SELECT COALESCE(AVG(cooking_minutes), 5.0) FROM menu_item WHERE cafeteria_id=? AND is_active=1")) {
                    ps.setInt(1, cafeteriaId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) avgCooking = rs.getDouble(1);
                    }
                }
            }
        }
        return new QueueSnapshot(called, waiting, avgCooking);
    }

    private synchronized QueueSnapshot getMemoryQueueSnapshot(int cafeteriaId) {
        int called = 0, waiting = 0;
        double cookSum = 0.0;

        for (OrderSummary o : MEMORY_ORDERS) {
            if (o.cafeteriaId == cafeteriaId) {
                if ("CALLED".equals(o.status)) {
                    called = Math.max(called, o.ticketNumber);
                } else if ("WAITING".equals(o.status)) {
                    waiting++;
                    cookSum += o.orderAvgCookingMinutes;
                }
            }
        }

        double avgCooking;
        if (waiting > 0) {
            avgCooking = cookSum / waiting;
        } else {
            avgCooking = 5.0;
            for (CafeteriaData c : MEMORY_CAFETERIAS) {
                if (c.id == cafeteriaId) {
                    avgCooking = c.getDefaultMenuAvgCookingTime();
                    break;
                }
            }
        }
        return new QueueSnapshot(called, waiting, avgCooking);
    }
}
