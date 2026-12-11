package bookstore;

public record AuthContext(
    String type,
    long principalId,
    long customerId,
    long staffId,
    String loginName,
    String displayName,
    int creditLevel,
    String staffRole,
    String csrfToken,
    boolean mustChangePassword
) {
    public boolean isCustomer() {
        return "CUSTOMER".equals(type);
    }

    public boolean isStaff() {
        return "STAFF".equals(type);
    }
}
