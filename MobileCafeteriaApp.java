import java.awt.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;

public class MobileCafeteriaApp extends JFrame {

    public static final String CARD_HOME = "HOME";
    public static final String CARD_MENU = "MENU";
    public static final String CARD_TEACHER = "TEACHER";
    public static final String CARD_PAY = "PAY";

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel screenContainer = new JPanel(cardLayout);
    private final Deque<String> historyStack = new ArrayDeque<>();
    private String currentCard = CARD_HOME;

    private final JLabel lblHeaderTitle = new JLabel("선문 학식 모바일", JLabel.CENTER);
    private final JLabel lblDidNumber = new JLabel("호출 대기");
    private final JLabel lblMyTicket = new JLabel("미발급");

    private final CafeteriaRepository repository = new CafeteriaRepository();
    private final List<CafeteriaData> cafeterias = new ArrayList<>();
    private CafeteriaData selectedCafeteria;

    private int pendingAmount = 0;
    private String pendingOrderSummary = "";
    private Map<MenuItemInfo, Integer> pendingCart = new LinkedHashMap<>();

    private int myTicketNumber = -1;
    private int myTicketCafeteriaId = -1;
    private int lastNotifiedCalledTicket = -1;

    private final HomeScreenPanel homePanel;
    private final MenuOrderScreenPanel menuPanel;
    private final TeacherScreenPanel teacherPanel;
    private final PaymentScreenPanel paymentPanel;

    public MobileCafeteriaApp() {
        setTitle("선문대 학식 모바일 키오스크 (고객용)");
        setSize(430, 820);
        setMinimumSize(new Dimension(380, 680));
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        initData();

        add(createTopBar(), BorderLayout.NORTH);

        homePanel = new HomeScreenPanel(this);
        menuPanel = new MenuOrderScreenPanel(this);
        teacherPanel = new TeacherScreenPanel(this);
        paymentPanel = new PaymentScreenPanel(this);

        screenContainer.add(homePanel, CARD_HOME);
        screenContainer.add(menuPanel, CARD_MENU);
        screenContainer.add(teacherPanel, CARD_TEACHER);
        screenContainer.add(paymentPanel, CARD_PAY);

        add(screenContainer, BorderLayout.CENTER);
        add(createBottomBar(), BorderLayout.SOUTH);

        // 2초마다 실시간 대기열 및 직원 호출 번호 동기화
        javax.swing.Timer timer = new javax.swing.Timer(2000, e -> syncQueueFromRepository());
        timer.start();

        syncQueueFromRepository();
        showScreen(CARD_HOME, false);
        setVisible(true);
    }

    private void initData() {
        cafeterias.clear();
        cafeterias.addAll(repository.getCafeterias());
        selectedCafeteria = cafeterias.get(0);
    }

    public void reloadMenusFromRepository() {
        int currentId = (selectedCafeteria != null) ? selectedCafeteria.id : -1;
        cafeterias.clear();
        cafeterias.addAll(repository.getCafeterias());
        for (CafeteriaData c : cafeterias) {
            if (c.id == currentId) {
                selectedCafeteria = c;
                break;
            }
        }
    }

    private JPanel createTopBar() {
        JPanel topWrapper = new JPanel(new BorderLayout());
        topWrapper.setBackground(new Color(25, 45, 85));

        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBackground(new Color(18, 32, 62));
        statusBar.setBorder(new EmptyBorder(4, 14, 4, 14));

        JLabel lblTime = new JLabel(new SimpleDateFormat("HH:mm").format(new Date()));
        lblTime.setForeground(Color.WHITE);
        lblTime.setFont(new Font("SansSerif", Font.BOLD, 11));

        boolean isOnline = !repository.isOfflineMode();
        JLabel lblSignal = new JLabel(isOnline ? "DB ONLINE · 5G" : "LOCAL SYNC · 5G");
        lblSignal.setForeground(isOnline ? new Color(130, 230, 150) : new Color(255, 210, 100));
        lblSignal.setFont(new Font("SansSerif", Font.BOLD, 11));

        statusBar.add(lblTime, BorderLayout.WEST);
        statusBar.add(lblSignal, BorderLayout.EAST);

        lblHeaderTitle.setForeground(Color.WHITE);
        lblHeaderTitle.setFont(new Font("SansSerif", Font.BOLD, 17));
        lblHeaderTitle.setBorder(new EmptyBorder(12, 12, 12, 12));

        topWrapper.add(statusBar, BorderLayout.NORTH);
        topWrapper.add(lblHeaderTitle, BorderLayout.CENTER);
        return topWrapper;
    }

    private JPanel createBottomBar() {
        JPanel bottomWrapper = new JPanel(new BorderLayout());
        bottomWrapper.setBackground(Color.WHITE);

        JPanel didBar = new JPanel(new GridLayout(1, 2, 6, 0));
        didBar.setBackground(new Color(240, 245, 255));
        didBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, new Color(200, 215, 240)),
                new EmptyBorder(6, 10, 6, 10)
        ));

        JPanel leftDid = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        leftDid.setOpaque(false);
        JLabel lblDidCaption = new JLabel("현장 호출:");
        lblDidCaption.setFont(new Font("SansSerif", Font.BOLD, 12));
        lblDidCaption.setForeground(new Color(30, 70, 150));
        lblDidNumber.setFont(new Font("SansSerif", Font.BOLD, 15));
        lblDidNumber.setForeground(new Color(210, 35, 35));
        leftDid.add(lblDidCaption);
        leftDid.add(lblDidNumber);

        JPanel rightDid = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        rightDid.setOpaque(false);
        JLabel lblMyCaption = new JLabel("내 대기번호:");
        lblMyCaption.setFont(new Font("SansSerif", Font.BOLD, 12));
        lblMyCaption.setForeground(new Color(40, 90, 60));
        lblMyTicket.setFont(new Font("SansSerif", Font.BOLD, 15));
        lblMyTicket.setForeground(new Color(25, 130, 65));
        rightDid.add(lblMyCaption);
        rightDid.add(lblMyTicket);

        didBar.add(leftDid);
        didBar.add(rightDid);

        JPanel navBar = new JPanel(new GridLayout(1, 2, 10, 0));
        navBar.setBackground(new Color(245, 246, 248));
        navBar.setBorder(new EmptyBorder(8, 16, 10, 16));

        JButton btnBack = new JButton("◀ 뒤로가기");
        JButton btnHome = new JButton("⌂ 식당 홈");

        btnBack.setFocusPainted(false);
        btnHome.setFocusPainted(false);

        btnBack.addActionListener(e -> goBack());
        btnHome.addActionListener(e -> goHome());

        navBar.add(btnBack);
        navBar.add(btnHome);

        bottomWrapper.add(didBar, BorderLayout.NORTH);
        bottomWrapper.add(navBar, BorderLayout.SOUTH);
        return bottomWrapper;
    }

    public void showScreen(String cardName, boolean recordHistory) {
        if (recordHistory && currentCard != null && !currentCard.equals(cardName)) {
            historyStack.push(currentCard);
        }
        currentCard = cardName;

        switch (cardName) {
            case CARD_HOME:
                lblHeaderTitle.setText("선문 학식 실시간 대기/주문");
                homePanel.refreshCards();
                break;
            case CARD_MENU:
                reloadMenusFromRepository();
                lblHeaderTitle.setText(selectedCafeteria.name + " - 메뉴 주문");
                menuPanel.loadCafeteria(selectedCafeteria);
                break;
            case CARD_TEACHER:
                reloadMenusFromRepository();
                lblHeaderTitle.setText(selectedCafeteria.name + " - 오늘의 메뉴");
                teacherPanel.loadTeacherMenu(selectedCafeteria);
                break;
            case CARD_PAY:
                lblHeaderTitle.setText("모바일 원스톱 결제");
                paymentPanel.setPaymentInfo(selectedCafeteria, pendingAmount, pendingOrderSummary);
                break;
        }

        syncQueueFromRepository();
        cardLayout.show(screenContainer, cardName);
        screenContainer.revalidate();
        screenContainer.repaint();
    }

    public void goBack() {
        if (!historyStack.isEmpty()) showScreen(historyStack.pop(), false);
        else showScreen(CARD_HOME, false);
    }

    public void goHome() {
        historyStack.clear();
        showScreen(CARD_HOME, false);
    }

    public void openCafeteriaOrder(CafeteriaData cafeteria) {
        this.selectedCafeteria = cafeteria;
        syncQueueFromRepository();
        if (cafeteria.name.contains("교직원")) showScreen(CARD_TEACHER, true);
        else showScreen(CARD_MENU, true);
    }

    public void startPayment(int amount, String summary, Map<MenuItemInfo, Integer> cartItems) {
        this.pendingAmount = amount;
        this.pendingOrderSummary = summary;
        this.pendingCart = new LinkedHashMap<>(cartItems);
        showScreen(CARD_PAY, true);
    }

    public void completeOrderAndReturnHome(String paymentMethodDetail) {
        try {
            int ticketNo = repository.createOrder(selectedCafeteria, pendingCart, pendingAmount, paymentMethodDetail);

            myTicketNumber = ticketNo;
            myTicketCafeteriaId = selectedCafeteria.id;
            lastNotifiedCalledTicket = -1;

            JOptionPane.showMessageDialog(
                    this,
                    String.format("결제 및 주문 접수가 완료되었습니다!\n\n식당: %s\n내역: %s\n결제금액: %,d원\n결제수단: %s\n발급 대기번호: %d번",
                            selectedCafeteria.name, pendingOrderSummary, pendingAmount, paymentMethodDetail, ticketNo),
                    "주문 완료",
                    JOptionPane.INFORMATION_MESSAGE
            );
            syncQueueFromRepository();
            goHome();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "주문 저장 오류:\n" + ex.getMessage(), "오류", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void syncQueueFromRepository() {
        if (selectedCafeteria == null) return;
        try {
            for (CafeteriaData c : cafeterias) {
                QueueSnapshot snap = repository.getQueueSnapshot(c.id);
                // 복잡도 계산식(대기 건수 × 평균 조리시간 + 혼잡 가중치) 지표 갱신
                c.updateMetrics(snap);

                if (c.id == selectedCafeteria.id) {
                    lblDidNumber.setText(snap.calledNumber == 0 ? "호출 대기" : snap.calledNumber + "번");
                }

                if (myTicketNumber > 0 && c.id == myTicketCafeteriaId
                        && snap.calledNumber == myTicketNumber
                        && lastNotifiedCalledTicket != myTicketNumber) {
                    lastNotifiedCalledTicket = myTicketNumber;
                    JOptionPane.showMessageDialog(this,
                            "[" + c.name + "] " + myTicketNumber + "번 고객님!\n주문하신 음식이 준비되었습니다. 배식구로 오세요!",
                            "음식 준비 완료 알림", JOptionPane.INFORMATION_MESSAGE);
                }
            }

            if (myTicketNumber > 0 && myTicketCafeteriaId == selectedCafeteria.id) {
                lblMyTicket.setText(myTicketNumber + "번");
            } else if (myTicketNumber > 0) {
                lblMyTicket.setText(myTicketNumber + "번(타식당)");
            } else {
                lblMyTicket.setText("미발급");
            }

            if (CARD_HOME.equals(currentCard)) {
                homePanel.refreshCards();
            }
        } catch (Exception ignored) {
        }
    }

    public List<CafeteriaData> getCafeterias() {
        return cafeterias;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(MobileCafeteriaApp::new);
    }
}

class HomeScreenPanel extends JPanel {
    private final MobileCafeteriaApp app;
    private final JPanel listPanel = new JPanel();

    public HomeScreenPanel(MobileCafeteriaApp app) {
        this.app = app;
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(12, 12, 12, 12));
        setBackground(new Color(245, 247, 250));

        JLabel lblGuide = new JLabel("원하는 식당을 선택해 메뉴 주문 및 대기를 확인하세요.");
        lblGuide.setFont(new Font("SansSerif", Font.BOLD, 13));
        add(lblGuide, BorderLayout.NORTH);

        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);

        for (CafeteriaData c : app.getCafeterias()) {
            listPanel.add(createCard(c));
            listPanel.add(Box.createVerticalStrut(12));
        }

        JScrollPane scrollPane = new JScrollPane(listPanel);
        scrollPane.setBorder(null);
        scrollPane.getViewport().setBackground(new Color(245, 247, 250));
        add(scrollPane, BorderLayout.CENTER);
    }

    private JPanel createCard(CafeteriaData c) {
        JPanel card = new JPanel(new BorderLayout(8, 8));
        card.setBackground(Color.WHITE);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 165));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(215, 222, 232), 1, true),
                new EmptyBorder(14, 14, 14, 14)
        ));

        JLabel lblName = new JLabel(c.name);
        lblName.setFont(new Font("SansSerif", Font.BOLD, 16));

        c.lblStatus = new JLabel(c.getCongestionText());
        c.lblStatus.setFont(new Font("SansSerif", Font.BOLD, 13));

        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(lblName, BorderLayout.WEST);
        topRow.add(c.lblStatus, BorderLayout.EAST);

        // 복잡도 계산식 상세 산출 근거 및 예상 대기시간 표시
        c.lblWait = new JLabel(c.getFormulaDetailText());
        c.lblWait.setFont(new Font("SansSerif", Font.PLAIN, 12));
        c.lblWait.setForeground(new Color(80, 90, 105));

        c.lblTime = new JLabel("예상 대기시간: " + c.getEstimatedMinutes() + "분");
        c.lblTime.setFont(new Font("SansSerif", Font.BOLD, 14));

        JPanel infoCol = new JPanel(new GridLayout(2, 1, 2, 2));
        infoCol.setOpaque(false);
        infoCol.add(c.lblWait);
        infoCol.add(c.lblTime);

        JButton btnOrder = new JButton("주문하기");
        btnOrder.setBackground(new Color(45, 115, 220));
        btnOrder.setForeground(Color.WHITE);
        btnOrder.setFocusPainted(false);
        btnOrder.addActionListener(e -> app.openCafeteriaOrder(c));

        card.add(topRow, BorderLayout.NORTH);
        card.add(infoCol, BorderLayout.CENTER);
        card.add(btnOrder, BorderLayout.SOUTH);

        applyStatusStyle(c);
        return card;
    }

    public void refreshCards() {
        for (CafeteriaData c : app.getCafeterias()) {
            if (c.lblStatus != null) {
                c.lblStatus.setText(c.getCongestionText());
                c.lblWait.setText(c.getFormulaDetailText());
                c.lblTime.setText("예상 대기시간: " + c.getEstimatedMinutes() + "분");
                applyStatusStyle(c);
            }
        }
    }

    private void applyStatusStyle(CafeteriaData c) {
        String s = c.getCongestionText();
        if (s.contains("혼잡")) c.lblStatus.setForeground(new Color(210, 45, 45));
        else if (s.contains("여유")) c.lblStatus.setForeground(new Color(35, 150, 65));
        else c.lblStatus.setForeground(new Color(210, 140, 0));
    }
}

class MenuOrderScreenPanel extends JPanel {
    private final MobileCafeteriaApp app;
    private CafeteriaData currentCafeteria;

    private final DefaultListModel<MenuItemInfo> menuModel = new DefaultListModel<>();
    private final JList<MenuItemInfo> menuList = new JList<>(menuModel);

    private final DefaultListModel<String> cartModel = new DefaultListModel<>();
    private final JList<String> cartList = new JList<>(cartModel);
    private final List<MenuItemInfo> cartItemsList = new ArrayList<>();

    private final JLabel lblTotal = new JLabel("합계: 0원");
    private int total = 0;

    public MenuOrderScreenPanel(MobileCafeteriaApp app) {
        this.app = app;
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(10, 12, 10, 12));

        JPanel catPanel = new JPanel(new GridLayout(1, 4, 6, 0));
        JButton btnAll = new JButton("전체");
        JButton btnKor = new JButton("한식");
        JButton btnWest = new JButton("양식/일식");
        JButton btnNoodle = new JButton("면류");

        btnAll.addActionListener(e -> filterMenu("전체"));
        btnKor.addActionListener(e -> filterMenu("한식"));
        btnWest.addActionListener(e -> filterMenu("양식/일식"));
        btnNoodle.addActionListener(e -> filterMenu("면류"));

        catPanel.add(btnAll); catPanel.add(btnKor); catPanel.add(btnWest); catPanel.add(btnNoodle);
        add(catPanel, BorderLayout.NORTH);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT);
        splitPane.setResizeWeight(0.55);

        JPanel topBox = new JPanel(new BorderLayout(4, 4));
        topBox.add(new JLabel("메뉴 목록"), BorderLayout.NORTH);
        topBox.add(new JScrollPane(menuList), BorderLayout.CENTER);

        JPanel bottomBox = new JPanel(new BorderLayout(4, 4));
        bottomBox.add(new JLabel("장바구니"), BorderLayout.NORTH);
        bottomBox.add(new JScrollPane(cartList), BorderLayout.CENTER);

        splitPane.setTopComponent(topBox);
        splitPane.setBottomComponent(bottomBox);
        add(splitPane, BorderLayout.CENTER);

        JPanel actionPanel = new JPanel(new BorderLayout(6, 6));
        lblTotal.setFont(new Font("SansSerif", Font.BOLD, 15));
        actionPanel.add(lblTotal, BorderLayout.NORTH);

        JPanel btnGrid = new JPanel(new GridLayout(1, 4, 6, 0));
        JButton btnAdd = new JButton("담기");
        JButton btnRemove = new JButton("삭제");
        JButton btnPay = new JButton("결제하기");
        JButton btnBack = new JButton("뒤로");

        btnPay.setBackground(new Color(40, 160, 75));
        btnPay.setForeground(Color.WHITE);

        btnAdd.addActionListener(e -> {
            MenuItemInfo selected = menuList.getSelectedValue();
            if (selected != null) {
                cartModel.addElement(selected.name + " (" + String.format("%,d원", selected.price) + ")");
                cartItemsList.add(selected);
                total += selected.price;
                updateTotalLabel();
            }
        });

        btnRemove.addActionListener(e -> {
            int idx = cartList.getSelectedIndex();
            if (idx >= 0) {
                MenuItemInfo removed = cartItemsList.remove(idx);
                total -= removed.price;
                cartModel.remove(idx);
                updateTotalLabel();
            }
        });

        btnPay.addActionListener(e -> {
            if (cartItemsList.isEmpty()) {
                JOptionPane.showMessageDialog(this, "장바구니가 비어 있습니다.");
                return;
            }
            Map<MenuItemInfo, Integer> groupedCart = new LinkedHashMap<>();
            for (MenuItemInfo item : cartItemsList) {
                groupedCart.put(item, groupedCart.getOrDefault(item, 0) + 1);
            }
            app.startPayment(total, cartItemsList.size() + "개 메뉴", groupedCart);
        });

        btnBack.addActionListener(e -> app.goBack());

        btnGrid.add(btnAdd); btnGrid.add(btnRemove); btnGrid.add(btnPay); btnGrid.add(btnBack);
        actionPanel.add(btnGrid, BorderLayout.SOUTH);
        add(actionPanel, BorderLayout.SOUTH);
    }

    public void loadCafeteria(CafeteriaData cafeteria) {
        this.currentCafeteria = cafeteria;
        cartModel.clear();
        cartItemsList.clear();
        total = 0;
        updateTotalLabel();
        filterMenu("전체");
    }

    private void filterMenu(String category) {
        menuModel.clear();
        if (currentCafeteria == null) return;
        for (MenuItemInfo m : currentCafeteria.menus) {
            if ("전체".equals(category) || category.equals(m.category)
                    || ("양식/일식".equals(category) && ("양식".equals(m.category) || "일식".equals(m.category)))) {
                menuModel.addElement(m);
            }
        }
        if (!menuModel.isEmpty()) menuList.setSelectedIndex(0);
    }

    private void updateTotalLabel() {
        lblTotal.setText(String.format("합계: %,d원", total));
    }
}

class TeacherScreenPanel extends JPanel {
    private final MobileCafeteriaApp app;
    private CafeteriaData currentCafeteria;
    private final DefaultListModel<String> listModel = new DefaultListModel<>();
    private final JList<String> menuJList = new JList<>(listModel);
    private final JLabel lblPrice = new JLabel("가격: 7,500원", JLabel.CENTER);
    private int unitPrice = 7500;

    public TeacherScreenPanel(MobileCafeteriaApp app) {
        this.app = app;
        setLayout(new BorderLayout(10, 10));
        setBorder(new EmptyBorder(14, 14, 14, 14));

        JLabel lblTitle = new JLabel("교직원 식당 오늘의 메뉴", JLabel.CENTER);
        lblTitle.setFont(new Font("SansSerif", Font.BOLD, 16));
        add(lblTitle, BorderLayout.NORTH);

        JPanel centerBox = new JPanel(new BorderLayout(8, 8));
        centerBox.add(new JScrollPane(menuJList), BorderLayout.CENTER);
        lblPrice.setFont(new Font("SansSerif", Font.BOLD, 15));
        centerBox.add(lblPrice, BorderLayout.SOUTH);
        add(centerBox, BorderLayout.CENTER);

        JPanel bottomButtons = new JPanel(new GridLayout(1, 2, 10, 0));
        JButton btnOrder = new JButton("주문하기");
        JButton btnBack = new JButton("뒤로가기");

        btnOrder.setBackground(new Color(45, 115, 220));
        btnOrder.setForeground(Color.WHITE);

        btnOrder.addActionListener(e -> {
            Map<MenuItemInfo, Integer> cart = new LinkedHashMap<>();
            if (currentCafeteria != null && !currentCafeteria.menus.isEmpty()) {
                cart.put(currentCafeteria.menus.get(0), 1);
            }
            app.startPayment(unitPrice, "교직원 식당 정식", cart);
        });
        btnBack.addActionListener(e -> app.goBack());

        bottomButtons.add(btnOrder);
        bottomButtons.add(btnBack);
        add(bottomButtons, BorderLayout.SOUTH);
    }

    public void loadTeacherMenu(CafeteriaData cafeteria) {
        this.currentCafeteria = cafeteria;
        listModel.clear();
        listModel.addElement("김치찌개");
        listModel.addElement("제육볶음");
        listModel.addElement("계란말이");
        listModel.addElement("샐러드");
        if (cafeteria != null && !cafeteria.menus.isEmpty()) unitPrice = cafeteria.menus.get(0).price;
        else unitPrice = 7500;
        lblPrice.setText(String.format("가격: %,d원", unitPrice));
    }
}

class PaymentScreenPanel extends JPanel {
    private final MobileCafeteriaApp app;
    private final JLabel lblSummary = new JLabel("", JLabel.CENTER);
    private final JLabel lblAmount = new JLabel("", JLabel.CENTER);
    private final JLabel lblSelectedMethod = new JLabel("결제수단을 선택해주세요.", JLabel.CENTER);
    private String selectedMethod = "";
    private int currentAmount = 0;

    public PaymentScreenPanel(MobileCafeteriaApp app) {
        this.app = app;
        setLayout(new BorderLayout(12, 12));
        setBorder(new EmptyBorder(16, 16, 16, 16));

        JPanel infoPanel = new JPanel(new GridLayout(3, 1, 6, 6));
        infoPanel.setBorder(new TitledBorder("주문 및 결제 정보"));
        lblSummary.setFont(new Font("SansSerif", Font.BOLD, 14));
        lblAmount.setFont(new Font("SansSerif", Font.BOLD, 18));
        lblAmount.setForeground(new Color(30, 80, 170));

        infoPanel.add(lblSummary);
        infoPanel.add(lblAmount);
        infoPanel.add(lblSelectedMethod);
        add(infoPanel, BorderLayout.NORTH);

        JPanel methodPanel = new JPanel(new GridLayout(3, 1, 10, 10));
        JButton btnCard = new JButton("신용 / 체크카드 결제");
        JButton btnMobile = new JButton("모바일 간편결제 (네이버/카카오/토스)");
        JButton btnTransfer = new JButton("실시간 계좌이체 (가상계좌 발급)");

        btnCard.addActionListener(e -> selectMethod("카드결제"));
        btnMobile.addActionListener(e -> selectMethod("간편결제"));
        btnTransfer.addActionListener(e -> selectMethod("계좌이체"));

        methodPanel.add(btnCard);
        methodPanel.add(btnMobile);
        methodPanel.add(btnTransfer);
        add(methodPanel, BorderLayout.CENTER);

        JPanel bottomPanel = new JPanel(new GridLayout(1, 2, 10, 0));
        JButton btnPayNow = new JButton("결제 진행하기");
        JButton btnBack = new JButton("뒤로가기");

        btnPayNow.setBackground(new Color(40, 160, 75));
        btnPayNow.setForeground(Color.WHITE);

        btnPayNow.addActionListener(e -> {
            if (selectedMethod.isEmpty()) {
                JOptionPane.showMessageDialog(this, "결제 수단을 먼저 선택하세요.");
                return;
            }
            if ("카드결제".equals(selectedMethod)) openCardPaymentDialog();
            else if ("간편결제".equals(selectedMethod)) openEasyPayDialog();
            else if ("계좌이체".equals(selectedMethod)) openAccountTransferDialog();
        });
        btnBack.addActionListener(e -> app.goBack());

        bottomPanel.add(btnPayNow);
        bottomPanel.add(btnBack);
        add(bottomPanel, BorderLayout.SOUTH);
    }

    public void setPaymentInfo(CafeteriaData cafeteria, int amount, String summary) {
        this.currentAmount = amount;
        this.selectedMethod = "";
        String cafName = (cafeteria != null) ? cafeteria.name : "학식";
        lblSummary.setText("식당: " + cafName + " (" + summary + ")");
        lblAmount.setText(String.format("결제금액: %,d원", currentAmount));
        lblSelectedMethod.setText("결제수단을 선택해주세요.");
    }

    private void selectMethod(String method) {
        this.selectedMethod = method;
        lblSelectedMethod.setText("선택된 결제수단: " + method);
    }

    private void openCardPaymentDialog() {
        JDialog dialog = new JDialog(app, "신용/체크카드 결제", true);
        dialog.setSize(420, 260);
        dialog.setLocationRelativeTo(app);
        dialog.setLayout(new BorderLayout(8, 8));

        JPanel jp1 = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 8));
        jp1.add(new JLabel("카드번호:"));
        JTextField tf1 = new JTextField(4), tf2 = new JTextField(4), tf3 = new JTextField(4), tf4 = new JTextField(4);
        jp1.add(tf1); jp1.add(new JLabel("-")); jp1.add(tf2); jp1.add(new JLabel("-"));
        jp1.add(tf3); jp1.add(new JLabel("-")); jp1.add(tf4);

        JPanel jp2 = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 8));
        jp2.add(new JLabel("CVC:"));
        JTextField tfCvc = new JTextField(4);
        jp2.add(tfCvc);
        jp2.add(new JLabel("비밀번호(앞2자리):"));
        JPasswordField pfPass = new JPasswordField(4);
        jp2.add(pfPass);

        JPanel jp3 = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 8));
        JButton jb1 = new JButton("결제 등록");
        JButton jb2 = new JButton("초기화");
        jb1.setBackground(new Color(40, 160, 75));
        jb1.setForeground(Color.WHITE);

        jb1.addActionListener(ev -> {
            if (tf1.getText().trim().isEmpty() || tf2.getText().trim().isEmpty()
                    || tf3.getText().trim().isEmpty() || tf4.getText().trim().isEmpty()
                    || tfCvc.getText().trim().isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "카드번호와 CVC를 모두 입력해주세요.");
                return;
            }
            String cardNum = tf1.getText().trim() + "-****-****-" + tf4.getText().trim();
            dialog.dispose();
            app.completeOrderAndReturnHome("카드결제 (" + cardNum + ")");
        });

        jb2.addActionListener(ev -> {
            tf1.setText(""); tf2.setText(""); tf3.setText(""); tf4.setText("");
            tfCvc.setText(""); pfPass.setText("");
        });

        jp3.add(jb1); jp3.add(jb2);
        dialog.add(jp1, BorderLayout.NORTH); dialog.add(jp2, BorderLayout.CENTER); dialog.add(jp3, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }

    private void openEasyPayDialog() {
        JDialog dialog = new JDialog(app, "간편결제 선택", true);
        dialog.setSize(380, 200);
        dialog.setLocationRelativeTo(app);
        dialog.setLayout(new BorderLayout(10, 10));

        JPanel jp1 = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 20));
        JLabel jl1 = new JLabel("결제하실 간편결제 종류를 선택해주세요");
        jl1.setFont(new Font("SansSerif", Font.BOLD, 14));
        jp1.add(jl1);

        JPanel jp2 = new JPanel(new GridLayout(1, 3, 8, 0));
        jp2.setBorder(new EmptyBorder(0, 12, 14, 12));
        JButton jb1 = new JButton("네이버 페이"), jb2 = new JButton("카카오 페이"), jb3 = new JButton("토스 페이");
        jb1.setBackground(new Color(3, 199, 90)); jb1.setForeground(Color.WHITE);
        jb2.setBackground(new Color(254, 229, 0));
        jb3.setBackground(new Color(0, 100, 255)); jb3.setForeground(Color.WHITE);

        jb1.addActionListener(ev -> { dialog.dispose(); app.completeOrderAndReturnHome("네이버 페이"); });
        jb2.addActionListener(ev -> { dialog.dispose(); app.completeOrderAndReturnHome("카카오 페이"); });
        jb3.addActionListener(ev -> { dialog.dispose(); app.completeOrderAndReturnHome("토스 페이"); });

        jp2.add(jb1); jp2.add(jb2); jp2.add(jb3);
        dialog.add(jp1, BorderLayout.CENTER); dialog.add(jp2, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }

    private void openAccountTransferDialog() {
        JDialog dialog = new JDialog(app, "실시간 계좌이체", true);
        dialog.setSize(430, 210);
        dialog.setLocationRelativeTo(app);
        dialog.setLayout(new BorderLayout(10, 10));

        Random r = new Random();
        JLabel accountLabel = new JLabel();
        accountLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
        accountLabel.setForeground(new Color(25, 80, 180));

        Runnable generateAccount = () -> accountLabel.setText(String.format("%04d-%04d-%04d-%04d",
                r.nextInt(10000), r.nextInt(10000), r.nextInt(10000), r.nextInt(10000)));
        generateAccount.run();

        JPanel jp1 = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 25));
        jp1.add(new JLabel("입금 계좌번호:"));
        jp1.add(new JLabel("[KB국민은행]"));
        jp1.add(accountLabel);

        JPanel jp2 = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 10));
        JButton jbConfirm = new JButton("이체 확인 및 결제완료");
        JButton jbRefresh = new JButton("새로고침");
        JButton jbCancel = new JButton("뒤로가기");
        jbConfirm.setBackground(new Color(40, 160, 75));
        jbConfirm.setForeground(Color.WHITE);

        jbConfirm.addActionListener(ev -> {
            String acc = accountLabel.getText();
            dialog.dispose();
            app.completeOrderAndReturnHome("계좌이체 (KB국민 " + acc + ")");
        });
        jbRefresh.addActionListener(ev -> generateAccount.run());
        jbCancel.addActionListener(ev -> dialog.dispose());

        jp2.add(jbConfirm); jp2.add(jbRefresh); jp2.add(jbCancel);
        dialog.add(jp1, BorderLayout.CENTER); dialog.add(jp2, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }
}
