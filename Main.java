package com.shaurya.expensesplit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * JAVA-P046 - Group Expense Split Calculator
 * Console application using OOP, ArrayList, HashMap, Collections, JDBC and Streams.
 */
public class Main {
    private static final Scanner SC = new Scanner(System.in);
    private static final String DB_URL = "jdbc:sqlite:expense_split.db";

    public static void main(String[] args) {
        try (Connection con = DriverManager.getConnection(DB_URL)) {
            createTables(con);
            System.out.println("\n==============================================");
            System.out.println("       GROUP EXPENSE SPLIT CALCULATOR");
            System.out.println("              JAVA-P046");
            System.out.println("==============================================");
            boolean running = true;
            while (running) {
                printMenu();
                int choice = readInt("Choose an option: ");
                try {
                    switch (choice) {
                        case 1 -> createGroup(con);
                        case 2 -> addMember(con);
                        case 3 -> showGroups(con);
                        case 4 -> recordExpense(con);
                        case 5 -> showExpenses(con);
                        case 6 -> showBalances(con);
                        case 7 -> recordSettlement(con);
                        case 8 -> outstandingReport(con);
                        case 9 -> running = false;
                        default -> System.out.println("Invalid option. Choose 1-9.");
                    }
                } catch (SQLException | IllegalArgumentException ex) {
                    System.out.println("Could not complete operation: " + ex.getMessage());
                }
            }
            System.out.println("Thank you for using Group Expense Split Calculator.");
        } catch (SQLException ex) {
            System.err.println("Database connection failed: " + ex.getMessage());
            System.err.println("Check that the application has permission to create expense_split.db.");
        }
    }

    private static void printMenu() {
        System.out.println("\n--------------- MAIN MENU ---------------");
        System.out.println("1. Create expense-sharing group");
        System.out.println("2. Add/register member");
        System.out.println("3. View groups and members");
        System.out.println("4. Record shared expense");
        System.out.println("5. View expenses");
        System.out.println("6. Calculate balances / settlement suggestions");
        System.out.println("7. Record a completed settlement");
        System.out.println("8. Outstanding balance report");
        System.out.println("9. Exit");
    }

    private static void createTables(Connection con) throws SQLException {
        String[] sql = {
            "CREATE TABLE IF NOT EXISTS expense_groups (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS members (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS group_members (group_id INTEGER NOT NULL, member_id INTEGER NOT NULL, PRIMARY KEY(group_id, member_id), FOREIGN KEY(group_id) REFERENCES expense_groups(id), FOREIGN KEY(member_id) REFERENCES members(id))",
            "CREATE TABLE IF NOT EXISTS expenses (id INTEGER PRIMARY KEY AUTOINCREMENT, group_id INTEGER NOT NULL, payer_id INTEGER NOT NULL, amount TEXT NOT NULL, category TEXT NOT NULL, note TEXT, created_at TEXT DEFAULT CURRENT_TIMESTAMP, FOREIGN KEY(group_id) REFERENCES expense_groups(id), FOREIGN KEY(payer_id) REFERENCES members(id))",
            "CREATE TABLE IF NOT EXISTS expense_shares (expense_id INTEGER NOT NULL, member_id INTEGER NOT NULL, share_amount TEXT NOT NULL, percentage TEXT NOT NULL, PRIMARY KEY(expense_id, member_id), FOREIGN KEY(expense_id) REFERENCES expenses(id), FOREIGN KEY(member_id) REFERENCES members(id))",
            "CREATE TABLE IF NOT EXISTS settlements (id INTEGER PRIMARY KEY AUTOINCREMENT, group_id INTEGER NOT NULL, from_member INTEGER NOT NULL, to_member INTEGER NOT NULL, amount TEXT NOT NULL, note TEXT, created_at TEXT DEFAULT CURRENT_TIMESTAMP, FOREIGN KEY(group_id) REFERENCES expense_groups(id), FOREIGN KEY(from_member) REFERENCES members(id), FOREIGN KEY(to_member) REFERENCES members(id))"
        };
        try (Statement st = con.createStatement()) {
            for (String statement : sql) st.execute(statement);
        }
    }

    private static void createGroup(Connection con) throws SQLException {
        String name = readText("Enter group name: ");
        if (name.isBlank()) throw new IllegalArgumentException("Group name cannot be empty.");
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO expense_groups(name) VALUES(?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name.trim());
            ps.executeUpdate();
            int groupId = lastId(con);
            System.out.println("Group created. Group ID: " + groupId);
            System.out.println("Now register members for this group.");
            int count = readInt("How many members do you want to add? ");
            if (count < 1) throw new IllegalArgumentException("A group needs at least one member.");
            for (int i = 0; i < count; i++) addMemberToGroup(con, groupId);
        }
    }

    private static void addMember(Connection con) throws SQLException {
        int groupId = chooseGroup(con);
        addMemberToGroup(con, groupId);
    }

    private static void addMemberToGroup(Connection con, int groupId) throws SQLException {
        String name = readText("Member name: ");
        if (name.isBlank()) throw new IllegalArgumentException("Member name cannot be empty.");
        con.setAutoCommit(false);
        try {
            int memberId;
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO members(name) VALUES(?)")) {
                ps.setString(1, name.trim());
                ps.executeUpdate();
            }
            memberId = lastId(con);
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO group_members(group_id, member_id) VALUES(?,?)")) {
                ps.setInt(1, groupId);
                ps.setInt(2, memberId);
                ps.executeUpdate();
            }
            con.commit();
            System.out.println("Member registered. Member ID: " + memberId);
        } catch (SQLException ex) {
            con.rollback();
            throw ex;
        } finally {
            con.setAutoCommit(true);
        }
    }

    private static void showGroups(Connection con) throws SQLException {
        String sql = "SELECT g.id, g.name, m.id AS member_id, m.name AS member_name " +
                     "FROM expense_groups g LEFT JOIN group_members gm ON g.id=gm.group_id " +
                     "LEFT JOIN members m ON gm.member_id=m.id ORDER BY g.id, m.id";
        Map<Integer, String> groups = new LinkedHashMap<>();
        Map<Integer, List<String>> members = new LinkedHashMap<>();
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                int id = rs.getInt("id");
                groups.put(id, rs.getString("name"));
                members.computeIfAbsent(id, k -> new ArrayList<>());
                String member = rs.getString("member_name");
                if (member != null) members.get(id).add(rs.getInt("member_id") + " - " + member);
            }
        }
        if (groups.isEmpty()) {
            System.out.println("No groups created yet.");
            return;
        }
        groups.forEach((id, name) -> {
            System.out.println("\nGroup " + id + ": " + name);
            List<String> list = members.get(id);
            if (list.isEmpty()) System.out.println("  No members");
            else list.forEach(m -> System.out.println("  " + m));
        });
    }

    private static void recordExpense(Connection con) throws SQLException {
        int groupId = chooseGroup(con);
        List<Member> members = getMembers(con, groupId);
        if (members.size() < 1) throw new IllegalArgumentException("Register members before adding expenses.");
        System.out.println("Group members:");
        members.forEach(m -> System.out.println(m.id + " - " + m.name));
        int payer = readInt("Payer member ID: ");
        requireMember(members, payer);
        BigDecimal amount = readMoney("Total expense amount: ");
        if (amount.signum() <= 0) throw new IllegalArgumentException("Amount must be greater than zero.");
        String category = readText("Category (food/travel/rent/etc.): ");
        String note = readText("Short description (optional): ");
        System.out.println("Split type: 1. Equal  2. Percentage-based");
        int splitType = readInt("Choose split type: ");
        if (splitType != 1 && splitType != 2) throw new IllegalArgumentException("Choose 1 or 2.");
        List<Member> participants = chooseParticipants(members);
        Map<Integer, BigDecimal> percentages = new LinkedHashMap<>();
        if (splitType == 1) {
            BigDecimal each = new BigDecimal("100").divide(
                    BigDecimal.valueOf(participants.size()), 8, RoundingMode.HALF_UP);
            for (Member m : participants) percentages.put(m.id, each);
        } else {
            BigDecimal total = BigDecimal.ZERO;
            for (Member m : participants) {
                BigDecimal p = readMoney("Percentage for " + m.name + " (0-100): ");
                if (p.signum() < 0 || p.compareTo(new BigDecimal("100")) > 0)
                    throw new IllegalArgumentException("Each percentage must be between 0 and 100.");
                percentages.put(m.id, p);
                total = total.add(p);
            }
            if (total.compareTo(new BigDecimal("100.00")) != 0)
                throw new IllegalArgumentException("Percentages must add up to exactly 100. Current total: " + total);
        }

        Map<Integer, BigDecimal> shares = calculateShares(amount, participants, percentages);
        con.setAutoCommit(false);
        try {
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO expenses(group_id,payer_id,amount,category,note) VALUES(?,?,?,?,?)")) {
                ps.setInt(1, groupId); ps.setInt(2, payer); ps.setString(3, amount.toPlainString());
                ps.setString(4, category); ps.setString(5, note); ps.executeUpdate();
            }
            int expenseId = lastId(con);
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO expense_shares(expense_id,member_id,share_amount,percentage) VALUES(?,?,?,?)")) {
                for (Member m : participants) {
                    ps.setInt(1, expenseId); ps.setInt(2, m.id);
                    ps.setString(3, shares.get(m.id).toPlainString());
                    ps.setString(4, percentages.get(m.id).toPlainString());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
            con.commit();
            System.out.println("Expense saved successfully. Expense ID: " + expenseId);
            shares.forEach((id, share) -> System.out.println("  Member " + id + " share: " + money(share)));
        } catch (SQLException ex) {
            con.rollback();
            throw ex;
        } finally {
            con.setAutoCommit(true);
        }
    }

    private static Map<Integer, BigDecimal> calculateShares(BigDecimal amount, List<Member> people,
                                                             Map<Integer, BigDecimal> percentages) {
        Map<Integer, BigDecimal> shares = new LinkedHashMap<>();
        BigDecimal assigned = BigDecimal.ZERO;
        for (int i = 0; i < people.size(); i++) {
            Member m = people.get(i);
            BigDecimal share;
            if (i == people.size() - 1) {
                share = amount.subtract(assigned).setScale(2, RoundingMode.HALF_UP);
            } else {
                share = amount.multiply(percentages.get(m.id))
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                assigned = assigned.add(share);
            }
            shares.put(m.id, share);
        }
        return shares;
    }

    private static List<Member> chooseParticipants(List<Member> members) {
        String raw = readText("Enter participant member IDs separated by commas: ");
        Set<Integer> ids = new LinkedHashSet<>();
        try {
            for (String part : raw.split(",")) ids.add(Integer.parseInt(part.trim()));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Enter valid numeric member IDs separated by commas.");
        }
        if (ids.isEmpty()) throw new IllegalArgumentException("Select at least one participant.");
        List<Member> selected = members.stream().filter(m -> ids.contains(m.id)).collect(Collectors.toList());
        if (selected.size() != ids.size()) throw new IllegalArgumentException("One or more IDs are not in this group.");
        return selected;
    }

    private static void showExpenses(Connection con) throws SQLException {
        int groupId = chooseGroup(con);
        String sql = "SELECT e.id,e.amount,e.category,e.note,e.created_at,m.name AS payer " +
                     "FROM expenses e JOIN members m ON e.payer_id=m.id WHERE e.group_id=? ORDER BY e.id";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                boolean found = false;
                while (rs.next()) {
                    found = true;
                    System.out.println("\nExpense #" + rs.getInt("id") + " | " + rs.getString("category") +
                            " | " + money(new BigDecimal(rs.getString("amount"))));
                    System.out.println("Paid by: " + rs.getString("payer") + " | " +
                            rs.getString("created_at") + " | " + rs.getString("note"));
                    showExpenseShares(con, rs.getInt("id"));
                }
                if (!found) System.out.println("No expenses recorded for this group.");
            }
        }
    }

    private static void showExpenseShares(Connection con, int expenseId) throws SQLException {
        String sql = "SELECT m.name,s.share_amount,s.percentage FROM expense_shares s " +
                     "JOIN members m ON s.member_id=m.id WHERE s.expense_id=?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, expenseId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next())
                    System.out.println("  " + rs.getString("name") + ": " +
                            money(new BigDecimal(rs.getString("share_amount"))) +
                            " (" + rs.getString("percentage") + "%)");
            }
        }
    }

    private static void showBalances(Connection con) throws SQLException {
        int groupId = chooseGroup(con);
        Map<Integer, BigDecimal> balances = calculateBalances(con, groupId);
        List<Member> members = getMembers(con, groupId);
        System.out.println("\nNET BALANCES (positive = should receive, negative = owes)");
        for (Member m : members) {
            BigDecimal value = balances.getOrDefault(m.id, BigDecimal.ZERO);
            System.out.println(m.name + ": " + (value.signum() >= 0 ? "+" : "") + money(value));
        }
        List<Transfer> transfers = simplify(balances);
        System.out.println("\nSUGGESTED SETTLEMENTS:");
        if (transfers.isEmpty()) System.out.println("Everyone is settled up.");
        else transfers.forEach(t -> System.out.println(nameOf(members, t.from) + " pays " +
                nameOf(members, t.to) + " " + money(t.amount)));
    }

    private static Map<Integer, BigDecimal> calculateBalances(Connection con, int groupId) throws SQLException {
        Map<Integer, BigDecimal> balances = new HashMap<>();
        for (Member m : getMembers(con, groupId)) balances.put(m.id, BigDecimal.ZERO);
        String expenseSql = "SELECT id,payer_id,amount FROM expenses WHERE group_id=?";
        try (PreparedStatement ps = con.prepareStatement(expenseSql)) {
            ps.setInt(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int payer = rs.getInt("payer_id");
                    BigDecimal amount = new BigDecimal(rs.getString("amount"));
                    balances.merge(payer, amount, BigDecimal::add);
                    try (PreparedStatement sharePs = con.prepareStatement(
                            "SELECT member_id,share_amount FROM expense_shares WHERE expense_id=?")) {
                        sharePs.setInt(1, rs.getInt("id"));
                        try (ResultSet shares = sharePs.executeQuery()) {
                            while (shares.next())
                                balances.merge(shares.getInt("member_id"),
                                        new BigDecimal(shares.getString("share_amount")).negate(), BigDecimal::add);
                        }
                    }
                }
            }
        }
        String settlementSql = "SELECT from_member,to_member,amount FROM settlements WHERE group_id=?";
        try (PreparedStatement ps = con.prepareStatement(settlementSql)) {
            ps.setInt(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal amount = new BigDecimal(rs.getString("amount"));
                    balances.merge(rs.getInt("from_member"), amount, BigDecimal::add);
                    balances.merge(rs.getInt("to_member"), amount.negate(), BigDecimal::add);
                }
            }
        }
        return balances;
    }

    private static List<Transfer> simplify(Map<Integer, BigDecimal> balances) {
        List<Integer> debtors = new ArrayList<>();
        List<Integer> creditors = new ArrayList<>();
        balances.forEach((id, value) -> {
            if (value.compareTo(new BigDecimal("-0.01")) < 0) debtors.add(id);
            else if (value.compareTo(new BigDecimal("0.01")) > 0) creditors.add(id);
        });
        Collections.sort(debtors);
        Collections.sort(creditors);
        List<Transfer> result = new ArrayList<>();
        int d = 0, c = 0;
        Map<Integer, BigDecimal> owes = new HashMap<>();
        Map<Integer, BigDecimal> receives = new HashMap<>();
        debtors.forEach(id -> owes.put(id, balances.get(id).abs()));
        creditors.forEach(id -> receives.put(id, balances.get(id)));
        while (d < debtors.size() && c < creditors.size()) {
            int debtor = debtors.get(d), creditor = creditors.get(c);
            BigDecimal amount = owes.get(debtor).min(receives.get(creditor)).setScale(2, RoundingMode.HALF_UP);
            if (amount.compareTo(new BigDecimal("0.01")) >= 0) result.add(new Transfer(debtor, creditor, amount));
            owes.put(debtor, owes.get(debtor).subtract(amount));
            receives.put(creditor, receives.get(creditor).subtract(amount));
            if (owes.get(debtor).compareTo(new BigDecimal("0.01")) < 0) d++;
            if (receives.get(creditor).compareTo(new BigDecimal("0.01")) < 0) c++;
        }
        return result;
    }

    private static void recordSettlement(Connection con) throws SQLException {
        int groupId = chooseGroup(con);
        Map<Integer, BigDecimal> balances = calculateBalances(con, groupId);
        List<Member> members = getMembers(con, groupId);
        List<Transfer> transfers = simplify(balances);
        if (transfers.isEmpty()) {
            System.out.println("No outstanding settlements to record.");
            return;
        }
        System.out.println("Suggested transfers:");
        for (int i = 0; i < transfers.size(); i++) {
            Transfer t = transfers.get(i);
            System.out.println((i + 1) + ". " + nameOf(members, t.from) + " -> " +
                    nameOf(members, t.to) + " : " + money(t.amount));
        }
        int index = readInt("Select transfer number: ") - 1;
        if (index < 0 || index >= transfers.size()) throw new IllegalArgumentException("Invalid transfer number.");
        Transfer t = transfers.get(index);
        BigDecimal amount = readMoney("Amount paid (maximum " + money(t.amount) + "): ");
        if (amount.signum() <= 0 || amount.compareTo(t.amount) > 0)
            throw new IllegalArgumentException("Settlement amount must be positive and cannot exceed suggested amount.");
        String note = readText("Settlement note/reference (optional): ");
        try (PreparedStatement ps = con.prepareStatement(
                "INSERT INTO settlements(group_id,from_member,to_member,amount,note) VALUES(?,?,?,?,?)")) {
            ps.setInt(1, groupId); ps.setInt(2, t.from); ps.setInt(3, t.to);
            ps.setString(4, amount.toPlainString()); ps.setString(5, note);
            ps.executeUpdate();
        }
        System.out.println("Settlement recorded successfully.");
    }

    private static void outstandingReport(Connection con) throws SQLException {
        int groupId = chooseGroup(con);
        List<Member> members = getMembers(con, groupId);
        Map<Integer, BigDecimal> balances = calculateBalances(con, groupId);
        System.out.println("\n========== OUTSTANDING BALANCE REPORT ==========");
        System.out.println("Group: " + groupName(con, groupId));
        balances.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    String status = entry.getValue().signum() > 0 ? "TO RECEIVE" :
                            entry.getValue().signum() < 0 ? "TO PAY" : "SETTLED";
                    System.out.printf("%-18s %-12s %s%n", nameOf(members, entry.getKey()),
                            status, money(entry.getValue().abs()));
                });
        System.out.println("\nPending simplified transfers:");
        List<Transfer> pending = simplify(balances);
        if (pending.isEmpty()) System.out.println("No outstanding balance.");
        else pending.forEach(t -> System.out.println(nameOf(members, t.from) + " -> " +
                nameOf(members, t.to) + " : " + money(t.amount)));
        System.out.println("================================================");
    }

    private static int chooseGroup(Connection con) throws SQLException {
        List<String> choices = new ArrayList<>();
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT id,name FROM expense_groups ORDER BY id")) {
            while (rs.next()) choices.add(rs.getInt("id") + " - " + rs.getString("name"));
        }
        if (choices.isEmpty()) throw new IllegalArgumentException("Create a group first.");
        System.out.println("Available groups:");
        choices.forEach(System.out::println);
        int id = readInt("Enter group ID: ");
        try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(*) FROM expense_groups WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && rs.getInt(1) == 0) throw new IllegalArgumentException("Group ID not found.");
            }
        }
        return id;
    }

    private static List<Member> getMembers(Connection con, int groupId) throws SQLException {
        List<Member> list = new ArrayList<>();
        try (PreparedStatement ps = con.prepareStatement(
                "SELECT m.id,m.name FROM members m JOIN group_members gm ON m.id=gm.member_id " +
                "WHERE gm.group_id=? ORDER BY m.id")) {
            ps.setInt(1, groupId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(new Member(rs.getInt("id"), rs.getString("name")));
            }
        }
        return list;
    }

    private static void requireMember(List<Member> members, int id) {
        if (members.stream().noneMatch(m -> m.id == id))
            throw new IllegalArgumentException("Member ID does not belong to this group.");
    }

    private static String nameOf(List<Member> members, int id) {
        return members.stream().filter(m -> m.id == id).map(m -> m.name).findFirst().orElse("Member " + id);
    }

    private static String groupName(Connection con, int id) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT name FROM expense_groups WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getString(1) : "Unknown"; }
        }
    }

    private static int lastId(Connection con) throws SQLException {
        try (Statement st = con.createStatement(); ResultSet rs = st.executeQuery("SELECT last_insert_rowid()")) {
            if (rs.next()) return rs.getInt(1);
        }
        throw new SQLException("Could not retrieve generated ID.");
    }

    private static int readInt(String prompt) {
        System.out.print(prompt);
        String value = SC.nextLine().trim();
        try { return Integer.parseInt(value); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("Please enter a whole number."); }
    }

    private static BigDecimal readMoney(String prompt) {
        System.out.print(prompt);
        try { return new BigDecimal(SC.nextLine().trim()).setScale(2, RoundingMode.HALF_UP); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("Enter a valid number."); }
    }

    private static String readText(String prompt) {
        System.out.print(prompt);
        return SC.nextLine().trim();
    }

    private static String money(BigDecimal amount) {
        return "Rs. " + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

}
