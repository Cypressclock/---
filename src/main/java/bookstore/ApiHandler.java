package bookstore;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ApiHandler {
    private final OrderService service;
    private final AuthService authService = new AuthService();
    private final StaffService staffService = new StaffService();
    private final CustomerAdminService customerAdminService = new CustomerAdminService();

    public ApiHandler(OrderService service) {
        this.service = service;
    }

    public HttpResponse handle(HttpRequest request) {
        try {
            return route(request);
        } catch (ApiException exception) {
            return HttpResponse.json(
                Map.of("error", exception.getMessage()),
                exception.status()
            );
        } catch (IllegalArgumentException exception) {
            return HttpResponse.json(Map.of("error", exception.getMessage()), 400);
        } catch (SQLException exception) {
            if ("45000".equals(exception.getSQLState())) {
                return HttpResponse.json(Map.of("error", exception.getMessage()), 409);
            }
            exception.printStackTrace(System.err);
            return HttpResponse.json(
                Map.of("error", "数据库操作失败，请查看服务端日志"),
                500
            );
        } catch (Exception exception) {
            exception.printStackTrace(System.err);
            return HttpResponse.json(Map.of("error", "服务器内部错误"), 500);
        }
    }

    private HttpResponse route(HttpRequest request) throws Exception {
        String path = request.path();
        String method = request.method();

        if ("GET".equals(method) && "/api/health".equals(path)) {
            return ok(service.health());
        }
        if ("GET".equals(method) && "/api/books".equals(path)) {
            return ok(service.books(queryParameter(request.rawQuery(), "q")));
        }
        if ("POST".equals(method) && "/api/auth/customer/login".equals(path)) {
            return loginCustomer(request);
        }
        if ("POST".equals(method) && "/api/auth/staff/login".equals(path)) {
            return loginStaff(request);
        }
        if ("POST".equals(method) && "/api/auth/register".equals(path)) {
            AuthContext registered = authService.registerCustomer(readJsonObject(request));
            return HttpResponse.json(orderedMap(
                "registered", true,
                "loginName", registered.loginName(),
                "message", "注册成功，请登录"
            ), 201);
        }
        if ("GET".equals(method) && "/api/auth/me".equals(path)) {
            return ok(authPayload(authService.authenticate(request), true));
        }
        if ("POST".equals(method) && "/api/auth/change-password".equals(path)) {
            AuthContext auth = authService.authenticate(request);
            if (auth == null) {
                throw new ApiException(401, "请先登录");
            }
            authService.requireCsrf(request, auth);
            Map<String, Object> body = readJsonObject(request);
            Map<String, Object> result = auth.isStaff()
                ? staffService.changeOwnPassword(
                    auth.staffId(),
                    Json.string(body, "currentPassword"),
                    Json.string(body, "newPassword")
                )
                : authService.changeCustomerPassword(
                    auth.customerId(),
                    Json.string(body, "currentPassword"),
                    Json.string(body, "newPassword")
                );
            return ok(result).withHeader(
                "Set-Cookie",
                AuthService.expiredSessionCookie()
            );
        }
        if ("POST".equals(method) && "/api/auth/logout".equals(path)) {
            AuthContext auth = authService.authenticate(request);
            if (auth != null) {
                authService.requireCsrf(request, auth);
            }
            authService.logout(request);
            return HttpResponse.json(Map.of("loggedOut", true), 200)
                .withHeader("Set-Cookie", AuthService.expiredSessionCookie());
        }

        if ("GET".equals(method) && "/api/customer/profile".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            return ok(service.customerProfile(auth.customerId()));
        }
        if ("GET".equals(method) && "/api/customer/addresses".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            return ok(service.addresses(auth.customerId()));
        }
        if ("POST".equals(method) && "/api/customer/profile".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            authService.requireCsrf(request, auth);
            return ok(service.updateCustomerProfile(
                auth.customerId(),
                readJsonObject(request)
            ));
        }
        if ("POST".equals(method) && "/api/customer/addresses".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            authService.requireCsrf(request, auth);
            return ok(service.saveAddress(auth.customerId(), readJsonObject(request)));
        }
        if ("POST".equals(method)
            && path.matches("/api/customer/addresses/[^/]+/default")) {
            AuthContext auth = authService.requireCustomer(request);
            authService.requireCsrf(request, auth);
            return ok(service.setDefaultAddress(
                auth.customerId(),
                Long.parseLong(path.split("/")[4])
            ));
        }
        if ("POST".equals(method)
            && path.matches("/api/customer/addresses/[^/]+/delete")) {
            AuthContext auth = authService.requireCustomer(request);
            authService.requireCsrf(request, auth);
            return ok(service.deleteAddress(
                auth.customerId(),
                Long.parseLong(path.split("/")[4])
            ));
        }
        if ("POST".equals(method) && "/api/customer/shortages".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            authService.requireCsrf(request, auth);
            return HttpResponse.json(
                service.createShortage(auth.customerId(), readJsonObject(request)),
                201
            );
        }
        if ("GET".equals(method) && "/api/customer/orders".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            return ok(service.customerOrders(auth.customerId()));
        }
        if ("POST".equals(method) && "/api/customer/recharge".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            authService.requireCsrf(request, auth);
            return ok(service.rechargeCustomer(
                auth.customerId(),
                readJsonObject(request)
            ));
        }
        if ("POST".equals(method) && "/api/orders".equals(path)) {
            AuthContext auth = authService.requireCustomer(request);
            authService.requireCsrf(request, auth);
            return ok(service.createOrder(auth.customerId(), readJsonObject(request)));
        }
        if ("POST".equals(method) && path.matches("/api/orders/[^/]+/pay")) {
            return payOrder(path.split("/")[3], request);
        }
        if ("POST".equals(method) && path.matches("/api/orders/[^/]+/ship")) {
            AuthContext auth = authService.requireStaff(
                request,
                "ADMIN",
                "SALES",
                "WAREHOUSE"
            );
            requirePasswordChanged(auth);
            authService.requireCsrf(request, auth);
            return ok(service.shipOrder(path.split("/")[3]));
        }
        if ("POST".equals(method) && path.matches("/api/orders/[^/]+/cancel")) {
            return cancelOrder(path.split("/")[3], request);
        }

        if (path.startsWith("/api/admin/")) {
            return adminRoute(request);
        }

        if ("OPTIONS".equals(method)) {
            return ok(new LinkedHashMap<String, Object>());
        }
        throw new ApiException(404, "接口不存在");
    }

    private HttpResponse adminRoute(HttpRequest request) throws Exception {
        String path = request.path();
        String method = request.method();
        AuthContext auth = authService.requireStaff(request);
        requirePasswordChanged(auth);

        if ("GET".equals(method) && "/api/admin/summary".equals(path)) {
            return ok(service.adminSummary());
        }
        if ("GET".equals(method) && "/api/admin/inventory".equals(path)) {
            return ok(service.inventory());
        }
        if ("GET".equals(method) && "/api/admin/publishers".equals(path)) {
            return ok(service.publishers());
        }
        if ("POST".equals(method) && "/api/admin/books/cover".equals(path)) {
            auth = authService.requireStaff(request, "ADMIN", "CATALOG", "WAREHOUSE");
            authService.requireCsrf(request, auth);
            return HttpResponse.json(service.saveBookCover(readJsonObject(request)), 201);
        }
        if ("POST".equals(method) && "/api/admin/books".equals(path)) {
            auth = authService.requireStaff(request, "ADMIN", "CATALOG", "WAREHOUSE");
            authService.requireCsrf(request, auth);
            return HttpResponse.json(
                service.createBook(auth.staffId(), readJsonObject(request)),
                201
            );
        }
        if ("GET".equals(method) && "/api/admin/orders".equals(path)) {
            return ok(service.adminOrders());
        }
        if ("GET".equals(method) && "/api/admin/shortages".equals(path)) {
            return ok(service.shortages());
        }
        if ("GET".equals(method) && "/api/admin/suppliers".equals(path)) {
            return ok(service.suppliers());
        }
        if ("GET".equals(method) && "/api/admin/purchase-orders".equals(path)) {
            return ok(service.purchaseOrders());
        }
        if ("GET".equals(method) && "/api/admin/customers".equals(path)) {
            authService.requireStaff(request, "ADMIN", "SALES");
            return ok(customerAdminService.listCustomers());
        }
        if ("POST".equals(method) && path.matches("/api/admin/customers/\\d+/balance")) {
            auth = authService.requireStaff(request, "ADMIN", "SALES");
            authService.requireCsrf(request, auth);
            return ok(customerAdminService.adjustBalance(
                auth.staffId(),
                pathLong(path, 4),
                readJsonObject(request)
            ));
        }
        if ("POST".equals(method) && path.matches("/api/admin/customers/\\d+/credit-level")) {
            auth = authService.requireStaff(request, "ADMIN", "SALES");
            authService.requireCsrf(request, auth);
            return ok(customerAdminService.setCreditLevel(
                auth.staffId(),
                pathLong(path, 4),
                Math.toIntExact(Json.longValue(readJsonObject(request), "creditLevel"))
            ));
        }
        if ("POST".equals(method) && path.matches("/api/admin/customers/\\d+/status")) {
            auth = authService.requireStaff(request, "ADMIN", "SALES");
            authService.requireCsrf(request, auth);
            Map<String, Object> body = readJsonObject(request);
            return ok(customerAdminService.setActive(
                auth.staffId(),
                pathLong(path, 4),
                booleanValue(body, "active")
            ));
        }
        if ("POST".equals(method) && path.matches("/api/admin/customers/\\d+/reset-password")) {
            auth = authService.requireStaff(request, "ADMIN", "SALES");
            authService.requireCsrf(request, auth);
            Map<String, Object> body = readJsonObject(request);
            return ok(customerAdminService.resetPassword(
                auth.staffId(),
                pathLong(path, 4),
                Json.string(body, "newPassword")
            ));
        }
        if ("GET".equals(method) && "/api/admin/staff".equals(path)) {
            authService.requireStaff(request, "ADMIN");
            return ok(staffService.listStaff());
        }
        if ("POST".equals(method) && "/api/admin/staff".equals(path)) {
            auth = authService.requireStaff(request, "ADMIN");
            authService.requireCsrf(request, auth);
            return HttpResponse.json(
                staffService.createStaff(auth.staffId(), readJsonObject(request)),
                201
            );
        }
        if ("POST".equals(method) && path.matches("/api/admin/staff/\\d+/status")) {
            auth = authService.requireStaff(request, "ADMIN");
            authService.requireCsrf(request, auth);
            Map<String, Object> body = readJsonObject(request);
            return ok(staffService.setActive(
                auth.staffId(),
                pathLong(path, 4),
                booleanValue(body, "active")
            ));
        }
        if ("POST".equals(method) && path.matches("/api/admin/staff/\\d+/role")) {
            auth = authService.requireStaff(request, "ADMIN");
            authService.requireCsrf(request, auth);
            Map<String, Object> body = readJsonObject(request);
            return ok(staffService.setRole(
                auth.staffId(),
                pathLong(path, 4),
                Json.string(body, "roleCode")
            ));
        }
        if ("POST".equals(method) && path.matches("/api/admin/staff/\\d+/reset-password")) {
            auth = authService.requireStaff(request, "ADMIN");
            authService.requireCsrf(request, auth);
            Map<String, Object> body = readJsonObject(request);
            return ok(staffService.resetPassword(
                auth.staffId(),
                pathLong(path, 4),
                Json.string(body, "newPassword")
            ));
        }
        if ("GET".equals(method) && "/api/admin/credit-policies".equals(path)) {
            authService.requireStaff(request, "ADMIN", "SALES");
            return ok(service.creditPolicies());
        }
        if ("GET".equals(method) && "/api/admin/series".equals(path)) {
            return ok(service.bookSeries());
        }
        if ("GET".equals(method) && "/api/admin/supplier-books".equals(path)) {
            long supplierId = Long.parseLong(
                queryParameter(request.rawQuery(), "supplierId")
            );
            return ok(service.supplierBooks(supplierId));
        }
        if ("POST".equals(method) && "/api/admin/supplier-books".equals(path)) {
            AuthContext staff = authService.requireStaff(
                request, "ADMIN", "PURCHASE", "CATALOG"
            );
            authService.requireCsrf(request, staff);
            return ok(service.saveSupplierBook(readJsonObject(request)));
        }
        if ("POST".equals(method) && "/api/admin/shortages".equals(path)) {
            AuthContext staff = authService.requireStaff(
                request, "ADMIN", "SALES", "PURCHASE"
            );
            authService.requireCsrf(request, staff);
            return HttpResponse.json(
                service.createShortage(null, readJsonObject(request)),
                201
            );
        }
        if ("POST".equals(method)
            && path.matches("/api/admin/customers/[^/]+/balance")) {
            AuthContext staff = authService.requireStaff(request, "ADMIN", "SALES");
            authService.requireCsrf(request, staff);
            return ok(service.rechargeCustomer(
                Long.parseLong(path.split("/")[4]),
                readJsonObject(request)
            ));
        }
        if ("POST".equals(method)
            && path.matches("/api/admin/customers/[^/]+/credit")) {
            AuthContext staff = authService.requireStaff(request, "ADMIN", "SALES");
            authService.requireCsrf(request, staff);
            return ok(service.updateCustomerCredit(
                Long.parseLong(path.split("/")[4]),
                readJsonObject(request)
            ));
        }
        if ("POST".equals(method) && "/api/admin/purchase-orders".equals(path)) {
            auth = authService.requireStaff(request, "ADMIN", "PURCHASE");
            authService.requireCsrf(request, auth);
            return HttpResponse.json(
                service.createPurchaseOrder(readJsonObject(request)),
                201
            );
        }
        if ("POST".equals(method)
            && path.matches("/api/admin/purchase-orders/[^/]+/receive")) {
            auth = authService.requireStaff(request, "ADMIN", "PURCHASE", "WAREHOUSE");
            authService.requireCsrf(request, auth);
            return ok(service.receivePurchaseOrder(
                path.split("/")[4],
                auth.staffId(),
                readJsonObject(request)
            ));
        }
        throw new ApiException(404, "管理接口不存在");
    }

    private HttpResponse payOrder(String orderNo, HttpRequest request)
        throws Exception {
        AuthContext auth = authService.authenticate(request);
        if (auth == null) {
            throw new ApiException(401, "请先登录");
        }
        authService.requireCsrf(request, auth);
        if (auth.isCustomer()) {
            if (service.orderCustomerId(orderNo) != auth.customerId()) {
                throw new ApiException(403, "不能操作其他顾客的订单");
            }
        } else if (!List.of("ADMIN", "SALES").contains(auth.staffRole())) {
            throw new ApiException(403, "当前员工角色不能记录付款");
        } else {
            requirePasswordChanged(auth);
        }
        return ok(service.payOrder(orderNo, readJsonObject(request)));
    }

    private HttpResponse cancelOrder(String orderNo, HttpRequest request)
        throws Exception {
        AuthContext auth = authService.authenticate(request);
        if (auth == null) {
            throw new ApiException(401, "请先登录");
        }
        authService.requireCsrf(request, auth);
        if (auth.isCustomer()) {
            if (service.orderCustomerId(orderNo) != auth.customerId()) {
                throw new ApiException(403, "不能操作其他顾客的订单");
            }
        } else if (!List.of("ADMIN", "SALES").contains(auth.staffRole())) {
            throw new ApiException(403, "当前员工角色不能取消订单");
        } else {
            requirePasswordChanged(auth);
        }
        return ok(service.cancelOrder(orderNo, readJsonObject(request)));
    }

    private HttpResponse loginCustomer(HttpRequest request) throws Exception {
        Map<String, Object> body = readJsonObject(request);
        LoginResult result = authService.loginCustomer(
            Json.string(body, "loginName"),
            Json.string(body, "password")
        );
        return loginResponse(result);
    }

    private HttpResponse loginStaff(HttpRequest request) throws Exception {
        Map<String, Object> body = readJsonObject(request);
        LoginResult result = authService.loginStaff(
            Json.string(body, "loginName"),
            Json.string(body, "password")
        );
        return loginResponse(result);
    }

    private HttpResponse loginResponse(LoginResult result) {
        return HttpResponse.json(authPayload(result.auth(), true), 200)
            .withHeader("Set-Cookie", AuthService.sessionCookie(result.sessionToken()));
    }

    private Map<String, Object> authPayload(AuthContext auth, boolean includeMetadata) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("authenticated", auth != null);
        if (auth == null) {
            return payload;
        }
        payload.put("type", auth.type());
        payload.put("customerId", auth.customerId() == 0 ? null : auth.customerId());
        payload.put("staffId", auth.staffId() == 0 ? null : auth.staffId());
        payload.put("displayName", auth.displayName());
        payload.put("loginName", auth.loginName());
        payload.put("staffRole", auth.staffRole());
        payload.put("mustChangePassword", auth.mustChangePassword());
        if (includeMetadata) {
            payload.put("csrfToken", auth.csrfToken());
        }
        return payload;
    }

    private Map<String, Object> readJsonObject(HttpRequest request) {
        String body = request.bodyText();
        if (body.isBlank()) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        return Json.object(Json.parse(body));
    }

    private HttpResponse ok(Object value) {
        return HttpResponse.json(value, 200);
    }

    private String queryParameter(String rawQuery, String key) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return "";
        }
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            String name = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            if (name.equals(key)) {
                return parts.length == 2
                    ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8)
                    : "";
            }
        }
        return "";
    }

    private long pathLong(String path, int index) {
        return Long.parseLong(path.split("/")[index]);
    }

    private boolean booleanValue(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value instanceof Boolean booleanValue) {
            return booleanValue;
        }
        if (value instanceof String text) {
            return Boolean.parseBoolean(text);
        }
        throw new IllegalArgumentException(key + " 必须为布尔值");
    }

    private void requirePasswordChanged(AuthContext auth) {
        if (auth.isStaff() && auth.mustChangePassword()) {
            throw new ApiException(403, "首次登录必须先修改密码");
        }
    }

    private static Map<String, Object> orderedMap(Object... values) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            map.put(String.valueOf(values[index]), values[index + 1]);
        }
        return map;
    }
}
