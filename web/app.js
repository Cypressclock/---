const state = {
  books: [],
  inventoryBooks: [],
  auth: null,
  profile: null,
  addresses: [],
  cart: new Map(),
  authKind: "customer",
  view: "shop",
  adminTab: "overview",
  adminCustomers: [],
  adminInventory: [],
  adminSuppliers: [],
  balanceCustomerId: null,
};

const coverColors = ["#315675", "#985442", "#5c735f", "#8c6a3d", "#5d536f", "#7c4b4d"];

const elements = {
  connection: document.querySelector("#connectionStatus"),
  accountButton: document.querySelector("#accountButton"),
  search: document.querySelector("#searchInput"),
  bookGrid: document.querySelector("#bookGrid"),
  resultText: document.querySelector("#bookResultText"),
  customerOrdersLogin: document.querySelector("#customerOrdersLogin"),
  checkoutAddress: document.querySelector("#checkoutAddress"),
  checkoutIdentity: document.querySelector("#checkoutIdentity"),
  customerSnapshot: document.querySelector("#customerSnapshot"),
  customerOrders: document.querySelector("#customerOrders"),
  cartDrawer: document.querySelector("#cartDrawer"),
  cartBackdrop: document.querySelector("#drawerBackdrop"),
  cartCount: document.querySelector("#cartCount"),
  cartItems: document.querySelector("#cartItems"),
  cartQuantity: document.querySelector("#cartQuantity"),
  cartTotal: document.querySelector("#cartTotal"),
  discountPreview: document.querySelector("#discountPreview"),
  checkoutButton: document.querySelector("#checkoutButton"),
  metricGrid: document.querySelector("#metricGrid"),
  inventoryBody: document.querySelector("#inventoryBody"),
  adminOrders: document.querySelector("#adminOrders"),
  shortageList: document.querySelector("#shortageList"),
  purchaseList: document.querySelector("#purchaseList"),
  supplierSelect: document.querySelector("#supplierSelect"),
  manualPurchaseForm: document.querySelector("#manualPurchaseForm"),
  manualPurchaseBook: document.querySelector("#manualPurchaseBook"),
  manualPurchaseSupplier: document.querySelector("#manualPurchaseSupplier"),
  manualPurchaseQuantity: document.querySelector("#manualPurchaseQuantity"),
  adminGate: document.querySelector("#adminGate"),
  adminWorkspace: document.querySelector("#adminWorkspace"),
  userTab: document.querySelector("#userTab"),
  usersPanel: document.querySelector("#usersPanel"),
  staffTab: document.querySelector("#staffTab"),
  staffPanel: document.querySelector("#staffPanel"),
  staffCreateForm: document.querySelector("#staffCreateForm"),
  staffList: document.querySelector("#staffList"),
  staffFormError: document.querySelector("#staffFormError"),
  customerAdminList: document.querySelector("#customerAdminList"),
  customerBalanceDialog: document.querySelector("#customerBalanceDialog"),
  customerBalanceForm: document.querySelector("#customerBalanceForm"),
  balanceCustomerName: document.querySelector("#balanceCustomerName"),
  balanceCurrentAmount: document.querySelector("#balanceCurrentAmount"),
  balanceAdjustAmount: document.querySelector("#balanceAdjustAmount"),
  balanceAdjustError: document.querySelector("#balanceAdjustError"),
  resultDialog: document.querySelector("#resultDialog"),
  orderResult: document.querySelector("#orderResult"),
  authDialog: document.querySelector("#authDialog"),
  registerDialog: document.querySelector("#registerDialog"),
  authForm: document.querySelector("#authForm"),
  authLoginName: document.querySelector("#authLoginName"),
  authPassword: document.querySelector("#authPassword"),
  authError: document.querySelector("#authError"),
  registerForm: document.querySelector("#registerForm"),
  registerError: document.querySelector("#registerError"),
  passwordDialog: document.querySelector("#passwordDialog"),
  passwordChangeForm: document.querySelector("#passwordChangeForm"),
  passwordChangeError: document.querySelector("#passwordChangeError"),
  rechargeDialog: document.querySelector("#rechargeDialog"),
  rechargeForm: document.querySelector("#rechargeForm"),
  rechargeAmount: document.querySelector("#rechargeAmount"),
  rechargeCurrentBalance: document.querySelector("#rechargeCurrentBalance"),
  rechargeError: document.querySelector("#rechargeError"),
  rechargeSubmit: document.querySelector("#rechargeSubmit"),
  toast: document.querySelector("#toast"),
};

document.addEventListener("DOMContentLoaded", initialize);

async function initialize() {
  if (new URLSearchParams(window.location.search).get("static") === "1") {
    document.body.classList.add("no-motion");
  }
  bindEvents();
  renderGuestCustomerArea();
  updateCart();
  try {
    await Promise.all([loadBooks(), loadAuth()]);
    markConnection(true);
    startInventoryPolling();
    if (new URLSearchParams(window.location.search).get("view") === "admin") {
      switchView("admin");
    }
  } catch (error) {
    markConnection(false);
    showToast(error.message, true);
  }
}

function bindEvents() {
  document.querySelectorAll(".nav-item").forEach((button) => {
    button.addEventListener("click", () => switchView(button.dataset.view));
  });
  document.querySelector("#searchButton").addEventListener("click", () => loadBooks());
  elements.search.addEventListener("keydown", (event) => {
    if (event.key === "Enter") loadBooks();
  });
  document.querySelector("#refreshBooks").addEventListener("click", () => loadBooks());
  document.querySelectorAll("[data-query]").forEach((button) => {
    button.addEventListener("click", () => {
      elements.search.value = button.dataset.query;
      loadBooks();
      document.querySelector(".catalog-section").scrollIntoView({ behavior: "smooth" });
    });
  });

  document.querySelector("#cartTrigger").addEventListener("click", openCart);
  document.querySelector("#closeCart").addEventListener("click", closeCart);
  elements.cartBackdrop.addEventListener("click", closeCart);
  elements.checkoutButton.addEventListener("click", createOrder);
  elements.accountButton.addEventListener("click", handleAccountButton);
  elements.customerOrdersLogin.addEventListener("click", () => openAuth("customer"));
  document.querySelector("#adminLoginButton").addEventListener("click", () => openAuth("staff"));
  elements.checkoutAddress.addEventListener("change", updateCartSummary);

  document.querySelectorAll(".auth-tab").forEach((button) => {
    button.addEventListener("click", () => setAuthKind(button.dataset.authKind));
  });
  elements.authForm.addEventListener("submit", submitLogin);
  document.querySelector("#showRegister").addEventListener("click", () => {
    elements.authDialog.close();
    elements.registerDialog.showModal();
  });
  elements.registerForm.addEventListener("submit", submitRegistration);
  document.querySelectorAll("[data-close-auth]").forEach((button) => {
    button.addEventListener("click", () => elements.authDialog.close());
  });
  document.querySelectorAll("[data-close-register]").forEach((button) => {
    button.addEventListener("click", () => elements.registerDialog.close());
  });

  document.querySelector("#refreshAdmin").addEventListener("click", () => loadAdmin());
  document.querySelector("#createPurchaseButton").addEventListener("click", createPurchaseOrder);
  elements.manualPurchaseForm.addEventListener("submit", createManualPurchaseOrder);
  document.querySelectorAll("[data-admin-tab]").forEach((button) => {
    button.addEventListener("click", () => switchAdminTab(button.dataset.adminTab));
  });
  elements.staffCreateForm.addEventListener("submit", createStaff);
  elements.passwordChangeForm.addEventListener("submit", changeOwnPassword);
  elements.customerBalanceForm.addEventListener("submit", submitCustomerBalance);
  document.querySelectorAll("[data-close-customer-balance]").forEach((button) => {
    button.addEventListener("click", () => elements.customerBalanceDialog.close());
  });
  elements.rechargeForm.addEventListener("submit", submitRecharge);
  document.querySelectorAll("[data-close-recharge]").forEach((button) => {
    button.addEventListener("click", () => elements.rechargeDialog.close());
  });
  document.querySelectorAll("[data-recharge-preset]").forEach((button) => {
    button.addEventListener("click", () => {
      elements.rechargeAmount.value = button.dataset.rechargePreset;
      elements.rechargeAmount.focus();
    });
  });
  elements.passwordDialog.addEventListener("cancel", (event) => {
    if (state.auth?.mustChangePassword) event.preventDefault();
  });
  document.querySelectorAll("[data-close-dialog]").forEach((button) => {
    button.addEventListener("click", () => elements.resultDialog.close());
  });
}

function switchView(view) {
  state.view = view;
  document.querySelectorAll(".view").forEach((section) => section.classList.remove("active"));
  document.querySelectorAll(".nav-item").forEach((button) => {
    button.classList.toggle("active", button.dataset.view === view);
  });
  document.querySelector(view === "shop" ? "#shopView" : "#adminView").classList.add("active");
  if (view === "admin") {
    if (!state.auth || state.auth.type !== "STAFF") {
      showAdminLocked();
    } else {
      loadAdmin();
    }
  }
  window.scrollTo({ top: 0, behavior: "smooth" });
}

async function loadAuth() {
  const auth = await api("/api/auth/me");
  if (!auth.authenticated) {
    setLoggedOutState();
    return;
  }
  state.auth = auth;
  elements.accountButton.textContent = `${auth.displayName} · 退出`;
  elements.customerOrdersLogin.hidden = true;
  if (auth.type === "CUSTOMER") {
    await loadCustomerData();
  } else {
    state.profile = null;
    state.addresses = [];
    renderStaffState();
  }
  if (auth.mustChangePassword) {
    showPasswordChangeDialog();
  }
  updateCheckoutIdentity();
}

function setLoggedOutState() {
  state.auth = null;
  state.profile = null;
  state.addresses = [];
  elements.accountButton.textContent = "登录";
  elements.customerOrdersLogin.hidden = false;
  if (elements.passwordDialog.open) elements.passwordDialog.close();
  renderGuestCustomerArea();
  showAdminLocked();
  updateCheckoutIdentity();
}

function renderStaffState() {
  elements.customerSnapshot.innerHTML = "";
  elements.customerOrders.innerHTML =
    '<div class="empty-state">员工账号不展示顾客个人订单，请使用工作台处理业务。</div>';
  elements.customerOrdersLogin.hidden = true;
}

async function handleAccountButton() {
  if (!state.auth) {
    openAuth("customer");
    return;
  }
  if (!window.confirm("确定退出当前账号吗？")) return;
  try {
    await api("/api/auth/logout", { method: "POST", body: "{}" });
    setLoggedOutState();
    switchView("shop");
    showToast("已退出登录");
  } catch (error) {
    showToast(error.message, true);
  }
}

function openAuth(kind = "customer") {
  setAuthKind(kind);
  elements.authError.hidden = true;
  elements.authForm.reset();
  elements.authDialog.showModal();
  setTimeout(() => elements.authLoginName.focus(), 50);
}

function setAuthKind(kind) {
  state.authKind = kind;
  document.querySelectorAll(".auth-tab").forEach((button) => {
    button.classList.toggle("active", button.dataset.authKind === kind);
  });
  document.querySelector("#authSubmit").textContent =
    kind === "staff" ? "员工登录" : "顾客登录";
  document.querySelector(".auth-switch").hidden = kind === "staff";
}

async function submitLogin(event) {
  event.preventDefault();
  elements.authError.hidden = true;
  document.querySelector("#authSubmit").disabled = true;
  try {
    await api(`/api/auth/${state.authKind}/login`, {
      method: "POST",
      body: JSON.stringify({
        loginName: elements.authLoginName.value.trim(),
        password: elements.authPassword.value,
      }),
      skipCsrf: true,
    });
    elements.authDialog.close();
    elements.authForm.reset();
    await loadAuth();
    state.authKind === "staff" ? switchView("admin") : switchView("shop");
    showToast("登录成功");
  } catch (error) {
    elements.authError.textContent = error.message;
    elements.authError.hidden = false;
  } finally {
    document.querySelector("#authSubmit").disabled = false;
  }
}

async function submitRegistration(event) {
  event.preventDefault();
  elements.registerError.hidden = true;
  const form = new FormData(elements.registerForm);
  const payload = Object.fromEntries(form.entries());
  try {
    await api("/api/auth/register", {
      method: "POST",
      body: JSON.stringify(payload),
      skipCsrf: true,
    });
    const password = payload.password;
    const loginName = payload.loginName;
    elements.registerDialog.close();
    elements.registerForm.reset();
    elements.authLoginName.value = loginName;
    elements.authPassword.value = password;
    setAuthKind("customer");
    elements.authDialog.showModal();
    showToast("注册成功，正在完成登录");
    elements.authForm.requestSubmit();
  } catch (error) {
    elements.registerError.textContent = error.message;
    elements.registerError.hidden = false;
  }
}

async function loadCustomerData() {
  const [profile, addresses, orders] = await Promise.all([
    api("/api/customer/profile"),
    api("/api/customer/addresses"),
    api("/api/customer/orders"),
  ]);
  state.profile = profile;
  state.addresses = addresses;
  renderCustomerSnapshot();
  renderAddressOptions();
  renderCustomerOrders(orders);
  updateCheckoutIdentity();
}

function renderGuestCustomerArea() {
  elements.customerSnapshot.innerHTML = `
    <div class="guest-panel">
      <p>登录后可查看个人资料、信用额度、订单和物流状态。</p>
      <button class="small-button primary" data-guest-login>顾客登录</button>
    </div>
  `;
  elements.customerOrders.innerHTML =
    '<div class="empty-state">订单与收货信息仅对当前登录顾客可见。</div>';
  document.querySelectorAll("[data-guest-login]").forEach((button) => {
    button.addEventListener("click", () => openAuth("customer"));
  });
  updateCartSummary();
}

function renderCustomerSnapshot() {
  const customer = state.profile;
  if (!customer) {
    renderGuestCustomerArea();
    return;
  }
  const creditText = customer.allowCredit
    ? (customer.creditLimit == null ? "不限额" : `额度 ¥${money(customer.creditLimit)}`)
    : "不可透支";
  elements.customerSnapshot.innerHTML = `
    <span>客户 <strong>${escapeHtml(customer.displayName)}</strong></span>
    <span>${escapeHtml(customer.levelName)} · 折扣 <strong>${discountPercent(customer.discountRate)}</strong></span>
    <span class="customer-balance-pill">
      账户余额 <strong>¥${money(customer.balance)}</strong>
      <button class="recharge-trigger" type="button" data-open-recharge>充值</button>
    </span>
    <span>信用规则 <strong>${creditText}</strong></span>
  `;
  document.querySelector("[data-open-recharge]")?.addEventListener("click", openRechargeDialog);
}

function openRechargeDialog() {
  if (!state.profile) {
    openAuth("customer");
    return;
  }
  elements.rechargeError.hidden = true;
  elements.rechargeForm.reset();
  elements.rechargeCurrentBalance.textContent = `¥${money(state.profile.balance)}`;
  elements.rechargeDialog.showModal();
  setTimeout(() => elements.rechargeAmount.focus(), 50);
}

async function submitRecharge(event) {
  event.preventDefault();
  elements.rechargeError.hidden = true;
  const amount = Number(elements.rechargeAmount.value);
  if (!Number.isFinite(amount) || amount < 1 || amount > 100000) {
    elements.rechargeError.textContent = "单次充值金额需在 1.00 至 100000.00 元之间";
    elements.rechargeError.hidden = false;
    return;
  }
  elements.rechargeSubmit.disabled = true;
  elements.rechargeSubmit.textContent = "充值处理中…";
  const idempotencyKey =
    `WEB-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
  try {
    const result = await api("/api/customer/recharge", {
      method: "POST",
      body: JSON.stringify({ amount, idempotencyKey }),
    });
    elements.rechargeDialog.close();
    elements.rechargeForm.reset();
    showToast(`充值成功，当前余额 ¥${money(result.balance)}`);
    await Promise.all([loadCustomerData(), loadBooks()]);
  } catch (error) {
    elements.rechargeError.textContent = error.message;
    elements.rechargeError.hidden = false;
  } finally {
    elements.rechargeSubmit.disabled = false;
    elements.rechargeSubmit.textContent = "确认充值";
  }
}

function renderAddressOptions() {
  const previous = Number(elements.checkoutAddress.value);
  elements.checkoutAddress.innerHTML = state.addresses.map((address) =>
    `<option value="${address.addressId}">${escapeHtml(address.receiverName)} · ${escapeHtml(
      `${address.province}${address.city}${address.district || ""}${address.addressLine}`
    )}</option>`
  ).join("");
  const selected = state.addresses.some((address) => address.addressId === previous)
    ? previous
    : state.addresses[0]?.addressId;
  if (selected) elements.checkoutAddress.value = String(selected);
}

function updateCheckoutIdentity() {
  if (state.auth?.type === "CUSTOMER" && state.profile) {
    elements.checkoutIdentity.innerHTML =
      `当前顾客：<strong>${escapeHtml(state.profile.displayName)}</strong> · ` +
      `${escapeHtml(state.profile.levelName)} · ${discountPercent(state.profile.discountRate)}`;
  } else {
    elements.checkoutIdentity.innerHTML =
      '结算需要顾客身份。<button type="button" data-checkout-login>登录或注册</button>';
    document.querySelectorAll("[data-checkout-login]").forEach((button) => {
      button.addEventListener("click", () => openAuth("customer"));
    });
  }
  updateCartSummary();
}

async function loadBooks({ silent = false } = {}) {
  if (!silent) {
    elements.bookGrid.innerHTML = '<div class="loading-state">正在从数据库读取图书目录…</div>';
  }
  const query = elements.search.value.trim();
  try {
    state.books = await api(`/api/books?q=${encodeURIComponent(query)}`);
    if (!query) {
      state.inventoryBooks = state.books;
      reconcileCartWithInventory(state.inventoryBooks);
    }
    renderBooks();
    markConnection(true);
  } catch (error) {
    if (!silent) {
      elements.bookGrid.innerHTML = `<div class="empty-state">${escapeHtml(error.message)}</div>`;
    }
    markConnection(false);
    if (!silent) throw error;
  }
}

function renderBooks() {
  elements.resultText.textContent = `共 ${state.books.length} 本 · 库存实时自动刷新`;
  if (state.books.length === 0) {
    elements.bookGrid.innerHTML =
      '<div class="empty-state">没有找到图书。试试书名、作者、出版社或关键词。</div>';
    return;
  }

  elements.bookGrid.innerHTML = state.books.map((book) => {
    const stockClass = book.available <= 3 ? "stock low" : "stock";
    const stockText = book.available > 0
      ? `可用 ${book.available} 本`
      : "库存为 0，暂不可购买";
    const keywords = (book.keywords || "").split(",").filter(Boolean).slice(0, 2);
    return `
      <article class="book-item">
        <div class="book-cover" style="--cover:${coverColors[book.coverTone % coverColors.length]}">
          <strong>${escapeHtml(shortTitle(book.title))}</strong>
          <small>${escapeHtml(book.publisher || "")}</small>
        </div>
        <div class="book-info">
          <h3 title="${escapeHtml(book.title)}">${escapeHtml(book.title)}</h3>
          <div class="book-meta">
            ${escapeHtml(book.authors || "作者信息待补充")}<br>
            ISBN ${escapeHtml(book.isbn)}
          </div>
          <div class="book-tags">
            ${keywords.map((word) => `<span>${escapeHtml(word)}</span>`).join("")}
          </div>
          <div class="book-bottom">
            <div>
              <span class="${stockClass}">${stockText}</span>
              <div class="price"><small>¥</small>${money(book.price)}</div>
            </div>
            <button class="add-cart" data-add-book="${book.bookId}"
                    ${book.available <= 0 ? "disabled" : ""}
                    aria-label="将《${escapeHtml(book.title)}》加入购物车">${book.available <= 0 ? "×" : "+"}</button>
          </div>
        </div>
      </article>
    `;
  }).join("");

  document.querySelectorAll("[data-add-book]").forEach((button) => {
    button.addEventListener("click", () => addToCart(Number(button.dataset.addBook)));
  });
}

function renderCustomerOrders(orders) {
  if (orders.length === 0) {
    elements.customerOrders.innerHTML =
      '<div class="empty-state">还没有订单。从上方目录挑几本喜欢的书吧。</div>';
    return;
  }
  elements.customerOrders.innerHTML = orders.map((order) => {
    const itemText = order.items.map((item) =>
      `${escapeHtml(item.title)} × ${item.quantity}`
    ).join(" · ");
    const remaining = Number(order.payableAmount) - Number(order.paidAmount);
    const canCancel = !["CANCELLED", "SHIPPED", "COMPLETED"].includes(order.status)
      && order.items.every((item) => item.shippedQuantity === 0);
    return `
      <article class="order-card">
        <div>
          <div class="order-no">${escapeHtml(order.orderNo)}</div>
          <div class="order-time">${formatDate(order.orderedAt)}</div>
        </div>
        <div class="order-books">
          <strong>${escapeHtml(itemText || "订单明细为空")}</strong><br>
          <span class="status ${order.status === "PARTIALLY_SHIPPED" ? "partial" : ""}">
            ${statusLabel(order.status)}
          </span>
          <span class="status ${remaining > 0 ? "unpaid" : ""}">${paymentStatusLabel(order.paymentStatus)}</span>
        </div>
        <div class="order-action">
          <div class="order-amount">
            <strong>¥${money(order.payableAmount)}</strong>
            <small>${remaining > 0 ? `待付 ¥${money(remaining)}` : "已结算"}</small>
          </div>
          <div>
            ${remaining > 0 && order.status !== "CANCELLED"
              ? `<button class="small-button primary" data-pay-order="${escapeHtml(order.orderNo)}">立即付款</button>`
              : ""}
            ${canCancel
              ? `<button class="small-button" data-cancel-order="${escapeHtml(order.orderNo)}">取消订单</button>`
              : ""}
          </div>
        </div>
      </article>
    `;
  }).join("");

  document.querySelectorAll("[data-pay-order]").forEach((button) => {
    button.addEventListener("click", () => payOrder(button.dataset.payOrder, button));
  });
  document.querySelectorAll("[data-cancel-order]").forEach((button) => {
    button.addEventListener("click", () => cancelOrder(button.dataset.cancelOrder, button));
  });
}

function addToCart(bookId) {
  const book = state.books.find((item) => item.bookId === bookId);
  if (!book) return;
  if (book.available <= 0) {
    showToast(`《${book.title}》库存为 0，暂时无法购买`, true);
    return;
  }
  const current = state.cart.get(bookId) || { book, quantity: 0 };
  if (current.quantity >= book.available) {
    showToast(`《${book.title}》最多可购买 ${book.available} 本`, true);
    return;
  }
  current.quantity += 1;
  state.cart.set(bookId, current);
  updateCart();
  showToast(`《${book.title}》已加入购物车`);
}

function updateCart() {
  const quantity = [...state.cart.values()].reduce((sum, item) => sum + item.quantity, 0);
  elements.cartCount.textContent = String(quantity);
  if (state.cart.size === 0) {
    elements.cartItems.innerHTML =
      '<div class="empty-state">购物车还是空的。<br>去书架挑选一本吧。</div>';
  } else {
    elements.cartItems.innerHTML = [...state.cart.values()].map(({ book, quantity: amount }) => `
      <div class="cart-item">
        <div>
          <strong>${escapeHtml(book.title)}</strong>
          <small>¥${money(book.price)} · 可用 ${book.available}</small>
        </div>
        <div class="quantity-control">
          <button data-decrease="${book.bookId}" aria-label="减少数量">−</button>
          <span>${amount}</span>
          <button data-increase="${book.bookId}" aria-label="增加数量"
                  ${amount >= book.available ? "disabled" : ""}>+</button>
        </div>
        <button class="remove-item" data-remove="${book.bookId}" aria-label="移除">×</button>
      </div>
    `).join("");
    document.querySelectorAll("[data-increase]").forEach((button) => {
      button.addEventListener("click", () => changeCart(Number(button.dataset.increase), 1));
    });
    document.querySelectorAll("[data-decrease]").forEach((button) => {
      button.addEventListener("click", () => changeCart(Number(button.dataset.decrease), -1));
    });
    document.querySelectorAll("[data-remove]").forEach((button) => {
      button.addEventListener("click", () => {
        state.cart.delete(Number(button.dataset.remove));
        updateCart();
      });
    });
  }
  updateCartSummary();
}

function changeCart(bookId, delta) {
  const item = state.cart.get(bookId);
  if (!item) return;
  if (delta > 0 && item.quantity >= item.book.available) {
    showToast(`《${item.book.title}》最多可购买 ${item.book.available} 本`, true);
    return;
  }
  item.quantity += delta;
  if (item.quantity <= 0) state.cart.delete(bookId);
  updateCart();
}

function updateCartSummary() {
  const discount = state.profile ? Number(state.profile.discountRate) : 1;
  let quantity = 0;
  let gross = 0;
  let stockInvalid = false;
  for (const { book, quantity: amount } of state.cart.values()) {
    quantity += amount;
    gross += Number(book.price) * amount;
    if (amount > book.available) stockInvalid = true;
  }
  elements.cartQuantity.textContent = String(quantity);
  elements.discountPreview.textContent = state.profile
    ? `${discountPercent(state.profile.discountRate)} · ${state.profile.levelName}`
    : "登录后计算";
  elements.cartTotal.textContent = `¥${money(gross * discount)}`;
  elements.checkoutButton.disabled =
    state.cart.size === 0
    || state.auth?.type !== "CUSTOMER"
    || !elements.checkoutAddress.value
    || stockInvalid;
}

function reconcileCartWithInventory(latestBooks) {
  const latest = new Map(latestBooks.map((book) => [book.bookId, book]));
  let changed = false;
  for (const [bookId, item] of state.cart.entries()) {
    const current = latest.get(bookId);
    if (!current || current.available <= 0) {
      state.cart.delete(bookId);
      changed = true;
    } else {
      item.book = current;
      if (item.quantity > current.available) {
        item.quantity = current.available;
        changed = true;
      }
    }
  }
  if (changed) {
    updateCart();
    showToast("库存发生变化，购物车数量已自动调整", true);
  }
}

let inventoryPollInFlight = false;
function startInventoryPolling() {
  window.setInterval(async () => {
    if (document.visibilityState !== "visible" || inventoryPollInFlight) return;
    inventoryPollInFlight = true;
    try {
      if (state.view === "shop") {
        const latestBooks = await api("/api/books");
        state.inventoryBooks = latestBooks;
        const latest = new Map(latestBooks.map((book) => [book.bookId, book]));
        state.books = state.books.map((book) => latest.get(book.bookId) || book);
        reconcileCartWithInventory(latestBooks);
        renderBooks();
      } else if (
        state.view === "admin"
        && state.auth?.type === "STAFF"
        && ["overview", "inventory"].includes(state.adminTab)
      ) {
        const [summary, inventory] = await Promise.all([
          api("/api/admin/summary"),
          api("/api/admin/inventory"),
        ]);
        state.adminInventory = inventory;
        renderMetrics(summary);
        renderInventory(inventory);
        renderManualPurchaseOptions();
      }
    } catch (error) {
      markConnection(false);
    } finally {
      inventoryPollInFlight = false;
    }
  }, 5000);
}

function openCart() {
  elements.cartDrawer.classList.add("open");
  elements.cartBackdrop.classList.add("open");
  elements.cartDrawer.setAttribute("aria-hidden", "false");
  updateCart();
}

function closeCart() {
  elements.cartDrawer.classList.remove("open");
  elements.cartBackdrop.classList.remove("open");
  elements.cartDrawer.setAttribute("aria-hidden", "true");
}

async function createOrder() {
  if (state.auth?.type !== "CUSTOMER") {
    openAuth("customer");
    return;
  }
  if (state.cart.size === 0) return;
  elements.checkoutButton.disabled = true;
  elements.checkoutButton.textContent = "正在创建订单…";
  const payload = {
    addressId: Number(elements.checkoutAddress.value),
    items: [...state.cart.values()].map(({ book, quantity }) => ({
      bookId: book.bookId,
      quantity,
    })),
  };
  try {
    const order = await api("/api/orders", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    state.cart.clear();
    updateCart();
    closeCart();
    showOrderResult(order);
    await Promise.all([loadBooks(), loadCustomerData()]);
  } catch (error) {
    showToast(error.message, true);
  } finally {
    elements.checkoutButton.textContent = "提交订单";
    updateCartSummary();
  }
}

function showOrderResult(order) {
  elements.orderResult.innerHTML = [
    ["订单号", order.orderNo],
    ["顾客", order.customerName],
    ["商品数量", order.totalQuantity],
    ["已预留库存", order.reservedQuantity],
    ["缺货待补", order.shortageQuantity],
    ["应付金额", `¥${money(order.payableAmount)}`],
  ].map(([label, value]) =>
    `<div class="result-line"><span>${escapeHtml(String(label))}</span><strong>${escapeHtml(
      String(value)
    )}</strong></div>`
  ).join("");
  elements.resultDialog.showModal();
}

async function payOrder(orderNo, button) {
  button.disabled = true;
  button.textContent = "处理中…";
  try {
    await api(`/api/orders/${encodeURIComponent(orderNo)}/pay`, {
      method: "POST",
      body: JSON.stringify({
        method: "ACCOUNT",
        idempotencyKey: `WEB-PAY-${orderNo}-${Date.now()}`,
      }),
    });
    showToast("付款成功，订单已更新");
    await Promise.all([loadCustomerData(), loadBooks()]);
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
    button.textContent = "立即付款";
  }
}

async function cancelOrder(orderNo, button) {
  const reason = window.prompt("请输入取消原因", "计划有变，取消订单");
  if (reason == null) return;
  button.disabled = true;
  button.textContent = "取消中…";
  try {
    await api(`/api/orders/${encodeURIComponent(orderNo)}/cancel`, {
      method: "POST",
      body: JSON.stringify({
        reason,
        idempotencyKey: `WEB-CANCEL-${orderNo}`,
      }),
    });
    showToast("订单已取消，已付款项退回账户余额");
    await Promise.all([loadCustomerData(), loadBooks()]);
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
    button.textContent = "取消订单";
  }
}

function showAdminLocked() {
  document.querySelector("#adminView").classList.add("locked");
  elements.adminGate.hidden = false;
  elements.adminWorkspace.hidden = true;
  elements.metricGrid.innerHTML = "";
  elements.inventoryBody.innerHTML = "";
  elements.adminOrders.innerHTML = "";
  elements.shortageList.innerHTML = "";
  elements.purchaseList.innerHTML = "";
  elements.customerAdminList.innerHTML = "";
}

function unlockAdmin() {
  document.querySelector("#adminView").classList.remove("locked");
  elements.adminGate.hidden = true;
  elements.adminWorkspace.hidden = false;
  const savedTab = localStorage.getItem("bookstore.adminTab") || state.adminTab || "overview";
  switchAdminTab(savedTab);
}

function switchAdminTab(tab) {
  const targetButton = document.querySelector(`[data-admin-tab="${tab}"]`);
  const allowed = targetButton && !targetButton.hidden;
  const activeTab = allowed ? tab : "overview";
  state.adminTab = activeTab;
  localStorage.setItem("bookstore.adminTab", activeTab);

  document.querySelectorAll("[data-admin-tab]").forEach((button) => {
    const active = button.dataset.adminTab === activeTab;
    button.classList.toggle("active", active);
    button.setAttribute("aria-selected", String(active));
  });
  document.querySelectorAll("[data-admin-panel]").forEach((panel) => {
    const active = panel.dataset.adminPanel === activeTab;
    panel.classList.toggle("active", active);
    panel.hidden = !active;
  });

  if (window.matchMedia("(max-width: 960px)").matches) {
    document.querySelector(`[data-admin-tab="${activeTab}"]`)?.scrollIntoView({
      behavior: "smooth",
      block: "nearest",
      inline: "center",
    });
  }
}

async function loadAdmin() {
  if (!state.auth || state.auth.type !== "STAFF") {
    showAdminLocked();
    return;
  }
  const isAdmin = state.auth.staffRole === "ADMIN";
  const canManageCustomers = ["ADMIN", "SALES"].includes(state.auth.staffRole);
  const canPurchase = ["ADMIN", "PURCHASE"].includes(state.auth.staffRole);
  elements.staffTab.hidden = !isAdmin;
  elements.userTab.hidden = !canManageCustomers;
  if (!isAdmin && state.adminTab === "staff") {
    state.adminTab = "overview";
  }
  if (!canManageCustomers && state.adminTab === "users") {
    state.adminTab = "overview";
  }
  unlockAdmin();
  document.querySelector("#refreshAdmin").disabled = true;
  try {
    const [summary, inventory, orders, shortages, suppliers, purchases, staffMembers, customers] =
      await Promise.all([
        api("/api/admin/summary"),
        api("/api/admin/inventory"),
        api("/api/admin/orders"),
        api("/api/admin/shortages"),
        api("/api/admin/suppliers"),
        api("/api/admin/purchase-orders"),
        isAdmin ? api("/api/admin/staff") : Promise.resolve([]),
        canManageCustomers ? api("/api/admin/customers") : Promise.resolve([]),
      ]);
    renderMetrics(summary);
    state.adminInventory = inventory;
    renderInventory(inventory);
    renderAdminOrders(orders);
    renderShortages(shortages);
    state.adminSuppliers = suppliers;
    renderSuppliers(suppliers);
    elements.manualPurchaseForm.hidden = !canPurchase;
    document.querySelector("#createPurchaseButton").hidden = !canPurchase;
    renderManualPurchaseOptions();
    renderPurchases(purchases);
    if (isAdmin) renderStaffMembers(staffMembers);
    if (canManageCustomers) {
      state.adminCustomers = customers;
      renderCustomerAdmin(customers);
    }
    markConnection(true);
  } catch (error) {
    showToast(error.message, true);
    markConnection(false);
  } finally {
    document.querySelector("#refreshAdmin").disabled = false;
  }
}

function renderStaffMembers(rows) {
  if (rows.length === 0) {
    elements.staffList.innerHTML = '<div class="empty-state">暂无员工账号。</div>';
    return;
  }
  const roleLabels = {
    ADMIN: "管理员",
    CATALOG: "目录管理员",
    PURCHASE: "采购员",
    SALES: "销售员",
    WAREHOUSE: "仓管员",
  };
  elements.staffList.innerHTML = rows.map((staff) => `
    <article class="staff-card">
      <div>
        <strong>${escapeHtml(staff.fullName)}</strong>
        <span>${escapeHtml(staff.username)} · ID ${staff.staffId}</span>
      </div>
      <div>
        <select class="staff-role-select" data-staff-role="${staff.staffId}">
          ${Object.entries(roleLabels).map(([code, label]) =>
            `<option value="${code}" ${staff.roleCode === code ? "selected" : ""}>${label}</option>`
          ).join("")}
        </select>
      </div>
      <div>
        <span class="status ${staff.active ? "" : "alert"}">${staff.active ? "已启用" : "已停用"}</span>
        ${staff.mustChangePassword ? '<span class="status unpaid">需改密</span>' : ""}
      </div>
      <div class="staff-card-actions">
        <button class="small-button" data-save-role="${staff.staffId}">保存角色</button>
        <button class="small-button" data-reset-staff-password="${staff.staffId}">重置密码</button>
        <button class="small-button ${staff.active ? "" : "primary"}"
                data-toggle-staff="${staff.staffId}"
                data-active="${staff.active}">
          ${staff.active ? "停用" : "启用"}
        </button>
      </div>
    </article>
  `).join("");

  document.querySelectorAll("[data-save-role]").forEach((button) => {
    button.addEventListener("click", () => saveStaffRole(
      Number(button.dataset.saveRole),
      button
    ));
  });
  document.querySelectorAll("[data-reset-staff-password]").forEach((button) => {
    button.addEventListener("click", () => resetStaffPassword(
      Number(button.dataset.resetStaffPassword)
    ));
  });
  document.querySelectorAll("[data-toggle-staff]").forEach((button) => {
    button.addEventListener("click", () => toggleStaffActive(
      Number(button.dataset.toggleStaff),
      button.dataset.active === "true",
      button
    ));
  });
}

function renderCustomerAdmin(rows) {
  if (rows.length === 0) {
    elements.customerAdminList.innerHTML = '<div class="empty-state">暂无顾客账号。</div>';
    return;
  }
  elements.customerAdminList.innerHTML = rows.map((customer) => {
    const active = customer.status === "ACTIVE";
    return `
      <article class="customer-admin-card">
        <div>
          <strong>${escapeHtml(customer.displayName)}</strong>
          <small>${escapeHtml(customer.loginName)} · ID ${customer.customerId}</small>
          <small>${escapeHtml(customer.email || customer.phone || "未填写联系方式")}</small>
        </div>
        <div class="customer-admin-figures">
          <span>余额 <strong>¥${money(customer.balance)}</strong></span>
          <span>${escapeHtml(customer.levelName)} · 折扣 ${discountPercent(customer.discountRate)}</span>
          <span>地址 ${customer.addressCount} 条</span>
          <span class="status ${active ? "" : "alert"}">${active ? "已启用" : "已停用"}</span>
          ${customer.mustChangePassword ? '<span class="status unpaid">需改密</span>' : ""}
        </div>
        <div class="customer-admin-actions">
          <button class="small-button primary" data-adjust-customer="${customer.customerId}">调整余额</button>
          <select class="customer-credit-select" data-customer-credit="${customer.customerId}">
            ${[1, 2, 3, 4, 5].map((level) =>
              `<option value="${level}" ${customer.creditLevel === level ? "selected" : ""}>${level} 级信用</option>`
            ).join("")}
          </select>
          <button class="small-button" data-save-customer-credit="${customer.customerId}">保存等级</button>
          <button class="small-button" data-reset-customer-password="${customer.customerId}">重置密码</button>
          <button class="small-button ${active ? "" : "primary"}"
                  data-toggle-customer="${customer.customerId}"
                  data-customer-active="${active}">${active ? "停用" : "启用"}</button>
        </div>
      </article>
    `;
  }).join("");

  document.querySelectorAll("[data-adjust-customer]").forEach((button) => {
    button.addEventListener("click", () =>
      openCustomerBalanceDialog(Number(button.dataset.adjustCustomer))
    );
  });
  document.querySelectorAll("[data-save-customer-credit]").forEach((button) => {
    button.addEventListener("click", () =>
      saveCustomerCreditLevel(Number(button.dataset.saveCustomerCredit), button)
    );
  });
  document.querySelectorAll("[data-reset-customer-password]").forEach((button) => {
    button.addEventListener("click", () =>
      resetCustomerPassword(Number(button.dataset.resetCustomerPassword))
    );
  });
  document.querySelectorAll("[data-toggle-customer]").forEach((button) => {
    button.addEventListener("click", () => toggleCustomerStatus(
      Number(button.dataset.toggleCustomer),
      button.dataset.customerActive === "true",
      button
    ));
  });
}

function openCustomerBalanceDialog(customerId) {
  const customer = state.adminCustomers.find((item) => item.customerId === customerId);
  if (!customer) return;
  state.balanceCustomerId = customerId;
  elements.balanceCustomerName.textContent = `${customer.displayName}（${customer.loginName}）`;
  elements.balanceCurrentAmount.textContent = `¥${money(customer.balance)}`;
  elements.balanceAdjustError.hidden = true;
  elements.customerBalanceForm.reset();
  elements.customerBalanceDialog.showModal();
  setTimeout(() => elements.balanceAdjustAmount.focus(), 50);
}

async function submitCustomerBalance(event) {
  event.preventDefault();
  elements.balanceAdjustError.hidden = true;
  const amount = Number(elements.balanceAdjustAmount.value);
  if (!Number.isFinite(amount) || amount === 0) {
    elements.balanceAdjustError.textContent = "调整金额不能为 0";
    elements.balanceAdjustError.hidden = false;
    return;
  }
  const form = new FormData(elements.customerBalanceForm);
  const submit = elements.customerBalanceForm.querySelector("button[type=submit]");
  submit.disabled = true;
  try {
    const result = await api(`/api/admin/customers/${state.balanceCustomerId}/balance`, {
      method: "POST",
      body: JSON.stringify({
        amount,
        reason: String(form.get("reason") || ""),
        idempotencyKey: `WEB-ADJUST-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
      }),
    });
    elements.customerBalanceDialog.close();
    showToast(`余额已更新为 ¥${money(result.balance)}`);
    await loadAdmin();
  } catch (error) {
    elements.balanceAdjustError.textContent = error.message;
    elements.balanceAdjustError.hidden = false;
  } finally {
    submit.disabled = false;
  }
}

async function saveCustomerCreditLevel(customerId, button) {
  const select = document.querySelector(`[data-customer-credit="${customerId}"]`);
  button.disabled = true;
  try {
    const result = await api(`/api/admin/customers/${customerId}/credit-level`, {
      method: "POST",
      body: JSON.stringify({ creditLevel: Number(select.value) }),
    });
    showToast(result.message);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
  }
}

async function resetCustomerPassword(customerId) {
  const newPassword = window.prompt("输入新的临时密码（至少 8 位，包含字母和数字）");
  if (newPassword == null) return;
  try {
    const result = await api(`/api/admin/customers/${customerId}/reset-password`, {
      method: "POST",
      body: JSON.stringify({ newPassword }),
    });
    showToast(result.message);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
  }
}

async function toggleCustomerStatus(customerId, currentlyActive, button) {
  button.disabled = true;
  try {
    const result = await api(`/api/admin/customers/${customerId}/status`, {
      method: "POST",
      body: JSON.stringify({ active: !currentlyActive }),
    });
    showToast(result.message);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
  }
}

async function createStaff(event) {
  event.preventDefault();
  elements.staffFormError.hidden = true;
  const form = new FormData(elements.staffCreateForm);
  const payload = Object.fromEntries(form.entries());
  const submit = elements.staffCreateForm.querySelector("button[type=submit]");
  submit.disabled = true;
  try {
    const result = await api("/api/admin/staff", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    elements.staffCreateForm.reset();
    showToast(`${result.fullName} 的员工账号已创建，首次登录需修改密码`);
    await loadAdmin();
  } catch (error) {
    elements.staffFormError.textContent = error.message;
    elements.staffFormError.hidden = false;
  } finally {
    submit.disabled = false;
  }
}

async function saveStaffRole(staffId, button) {
  const select = document.querySelector(`[data-staff-role="${staffId}"]`);
  button.disabled = true;
  try {
    const result = await api(`/api/admin/staff/${staffId}/role`, {
      method: "POST",
      body: JSON.stringify({ roleCode: select.value }),
    });
    showToast(result.message);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
  }
}

async function toggleStaffActive(staffId, currentlyActive, button) {
  button.disabled = true;
  try {
    const result = await api(`/api/admin/staff/${staffId}/status`, {
      method: "POST",
      body: JSON.stringify({ active: !currentlyActive }),
    });
    showToast(result.message);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
  }
}

async function resetStaffPassword(staffId) {
  const newPassword = window.prompt("输入新的临时密码（至少 8 位，包含字母和数字）");
  if (newPassword == null) return;
  try {
    const result = await api(`/api/admin/staff/${staffId}/reset-password`, {
      method: "POST",
      body: JSON.stringify({ newPassword }),
    });
    showToast(result.message);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
  }
}

function showPasswordChangeDialog() {
  elements.passwordChangeError.hidden = true;
  elements.passwordChangeForm.reset();
  elements.passwordDialog.showModal();
}

async function changeOwnPassword(event) {
  event.preventDefault();
  elements.passwordChangeError.hidden = true;
  const form = new FormData(elements.passwordChangeForm);
  const currentPassword = String(form.get("currentPassword") || "");
  const newPassword = String(form.get("newPassword") || "");
  const confirmPassword = String(form.get("confirmPassword") || "");
  if (newPassword !== confirmPassword) {
    elements.passwordChangeError.textContent = "两次输入的新密码不一致";
    elements.passwordChangeError.hidden = false;
    return;
  }
  const submit = elements.passwordChangeForm.querySelector("button[type=submit]");
  submit.disabled = true;
  const loginKind = state.auth?.type === "CUSTOMER" ? "customer" : "staff";
  try {
    await api("/api/auth/change-password", {
      method: "POST",
      body: JSON.stringify({ currentPassword, newPassword }),
    });
    elements.passwordDialog.close();
    setLoggedOutState();
    showToast("密码已修改，请使用新密码重新登录");
    openAuth(loginKind);
  } catch (error) {
    elements.passwordChangeError.textContent = error.message;
    elements.passwordChangeError.hidden = false;
  } finally {
    submit.disabled = false;
  }
}

function renderMetrics(summary) {
  const cards = [
    ["图书品种", summary.inventory.bookCount, `${summary.inventory.onHand} 本在库`],
    ["当前预留", summary.inventory.reserved, "已分配给顾客订单"],
    ["低库存", summary.inventory.lowStock, "低于设定最低库存"],
    ["待处理缺书", summary.openShortages, `${summary.orders.orderCount} 个历史订单`],
  ];
  elements.metricGrid.innerHTML = cards.map(([label, value, note], index) => `
    <article class="metric-card" data-index="0${index + 1}">
      <span>${label}</span>
      <strong>${value}</strong>
      <small>${note}</small>
    </article>
  `).join("");
}

function renderInventory(rows) {
  const canPurchase = ["ADMIN", "PURCHASE"].includes(state.auth?.staffRole);
  elements.inventoryBody.innerHTML = rows.map((row) => `
    <tr>
      <td>${escapeHtml(row.title)}</td>
      <td>${escapeHtml(row.isbn)}</td>
      <td>${row.onHand}</td>
      <td>${row.reserved}</td>
      <td><strong>${row.available}</strong></td>
      <td>${row.minStock}</td>
      <td><span class="status ${row.belowMinStock ? "alert" : ""}">
        ${row.belowMinStock ? "需要补货" : "库存正常"}
      </span>
      ${canPurchase
        ? `<button class="small-button inventory-replenish" data-replenish-book="${row.bookId}">补货</button>`
        : ""}
      </td>
    </tr>
  `).join("");
  document.querySelectorAll("[data-replenish-book]").forEach((button) => {
    button.addEventListener("click", () =>
      startManualReplenishment(Number(button.dataset.replenishBook))
    );
  });
}

function renderAdminOrders(orders) {
  if (orders.length === 0) {
    elements.adminOrders.innerHTML = '<div class="empty-state">目前没有订单。</div>';
    return;
  }
  elements.adminOrders.innerHTML = orders.slice(0, 20).map((order) => {
    const reserved = order.items.reduce((sum, item) => sum + item.reservedQuantity, 0);
    const canShip = reserved > 0 && !["CANCELLED", "COMPLETED"].includes(order.status);
    const canCancel = order.items.every((item) => item.shippedQuantity === 0)
      && !["CANCELLED", "COMPLETED"].includes(order.status);
    return `
      <article class="admin-order-card">
        <div class="admin-order-head">
          <code>${escapeHtml(order.orderNo)}</code>
          <span class="status ${order.status === "PARTIALLY_SHIPPED" ? "partial" : ""}">
            ${statusLabel(order.status)}
          </span>
        </div>
        <div class="admin-order-meta">
          <span>${escapeHtml(order.customerName)}</span>
          <span>¥${money(order.payableAmount)}</span>
          <span>可发 ${reserved} 本</span>
          ${canShip
            ? `<button class="small-button primary" data-ship-order="${escapeHtml(order.orderNo)}">发货</button>`
            : ""}
          ${canCancel
            ? `<button class="small-button" data-admin-cancel="${escapeHtml(order.orderNo)}">取消</button>`
            : ""}
        </div>
      </article>
    `;
  }).join("");
  document.querySelectorAll("[data-ship-order]").forEach((button) => {
    button.addEventListener("click", () => shipOrder(button.dataset.shipOrder, button));
  });
  document.querySelectorAll("[data-admin-cancel]").forEach((button) => {
    button.addEventListener("click", () => cancelOrder(button.dataset.adminCancel, button));
  });
}

function renderShortages(rows) {
  if (rows.length === 0) {
    elements.shortageList.innerHTML = '<div class="empty-state">暂无开放缺书申请。</div>';
    return;
  }
  elements.shortageList.innerHTML = rows.map((row) => `
    <label class="shortage-card selectable">
      <input type="checkbox" value="${row.shortageId}" data-shortage-check>
      <div>
        <strong>${escapeHtml(row.title)}</strong>
        <span>${escapeHtml(row.customerName || "内部补货")} · ${row.source}</span>
      </div>
      <div class="shortage-count">${row.quantity}</div>
    </label>
  `).join("");
  document.querySelectorAll("[data-shortage-check]").forEach((checkbox) => {
    checkbox.addEventListener("change", () => {
      checkbox.closest(".shortage-card").classList.toggle("selected", checkbox.checked);
    });
  });
}

function renderSuppliers(rows) {
  const options = rows.map((supplier) =>
    `<option value="${supplier.supplierId}">${escapeHtml(supplier.supplierName)}</option>`
  ).join("");
  elements.supplierSelect.innerHTML = options;
  elements.manualPurchaseSupplier.innerHTML = options;
}

function renderManualPurchaseOptions() {
  const previous = Number(elements.manualPurchaseBook.value);
  elements.manualPurchaseBook.innerHTML = state.adminInventory.map((book) =>
    `<option value="${book.bookId}">${escapeHtml(book.title)} · 可用 ${book.available} / 最低 ${book.minStock}</option>`
  ).join("");
  if (state.adminInventory.some((book) => book.bookId === previous)) {
    elements.manualPurchaseBook.value = String(previous);
  }
}

function startManualReplenishment(bookId) {
  switchAdminTab("shortages");
  elements.manualPurchaseBook.value = String(bookId);
  const book = state.adminInventory.find((item) => item.bookId === bookId);
  if (book) {
    const suggested = Math.max(1, book.minStock * 2 - book.onHand);
    elements.manualPurchaseQuantity.value = String(suggested);
  }
  setTimeout(() => elements.manualPurchaseQuantity.focus(), 100);
}

async function createManualPurchaseOrder(event) {
  event.preventDefault();
  const bookId = Number(elements.manualPurchaseBook.value);
  const supplierId = Number(elements.manualPurchaseSupplier.value);
  const quantity = Number(elements.manualPurchaseQuantity.value);
  if (!bookId || !supplierId || !Number.isInteger(quantity) || quantity < 1) {
    showToast("请选择图书、供应商并填写有效补货数量", true);
    return;
  }
  const submit = elements.manualPurchaseForm.querySelector("button[type=submit]");
  submit.disabled = true;
  submit.textContent = "生成中…";
  try {
    const result = await api("/api/admin/purchase-orders", {
      method: "POST",
      body: JSON.stringify({
        supplierId,
        items: [{ bookId, quantity }],
      }),
    });
    showToast(`主动补货采购单 ${result.purchaseNo} 已生成`);
    elements.manualPurchaseQuantity.value = "1";
    await loadAdmin();
    switchAdminTab("purchases");
  } catch (error) {
    showToast(error.message, true);
  } finally {
    submit.disabled = false;
    submit.textContent = "生成采购单";
  }
}

function renderPurchases(rows) {
  if (rows.length === 0) {
    elements.purchaseList.innerHTML = '<div class="empty-state">尚未创建采购单。</div>';
    return;
  }
  elements.purchaseList.innerHTML = rows.map((row) => {
    const progress = row.quantity > 0 ? Math.round(row.receivedQuantity / row.quantity * 100) : 0;
    return `
      <article class="purchase-card">
        <div>
          <code>${escapeHtml(row.purchaseNo)}</code>
          <strong>${escapeHtml(row.title)}</strong>
          <div class="purchase-meta">${escapeHtml(row.supplierName)} · ${statusLabel(row.status)}</div>
        </div>
        <div class="purchase-progress">
          <div class="progress-track"><i style="width:${progress}%"></i></div>
          <span>${row.receivedQuantity}/${row.quantity}</span>
        </div>
        <div>
          ${row.remainingQuantity > 0
            ? `<button class="small-button primary"
                data-receive-purchase="${escapeHtml(row.purchaseNo)}"
                data-book-id="${row.bookId}">登记全部到货</button>`
            : '<span class="status">已全部到货</span>'}
        </div>
      </article>
    `;
  }).join("");
  document.querySelectorAll("[data-receive-purchase]").forEach((button) => {
    button.addEventListener("click", () => receivePurchase(
      button.dataset.receivePurchase,
      Number(button.dataset.bookId),
      button
    ));
  });
}

async function createPurchaseOrder() {
  const shortageIds = [...document.querySelectorAll("[data-shortage-check]:checked")]
    .map((checkbox) => Number(checkbox.value));
  if (shortageIds.length === 0) {
    showToast("请先选择缺书记录", true);
    return;
  }
  const button = document.querySelector("#createPurchaseButton");
  button.disabled = true;
  try {
    const result = await api("/api/admin/purchase-orders", {
      method: "POST",
      body: JSON.stringify({
        supplierId: Number(elements.supplierSelect.value),
        shortageIds,
      }),
    });
    showToast(`采购单 ${result.purchaseNo} 已创建`);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
  } finally {
    button.disabled = false;
  }
}

async function receivePurchase(purchaseNo, bookId, button) {
  button.disabled = true;
  button.textContent = "入库中…";
  try {
    const result = await api(
      `/api/admin/purchase-orders/${encodeURIComponent(purchaseNo)}/receive`,
      {
        method: "POST",
        body: JSON.stringify({
          bookId,
          locationCode: "MAIN-A",
          idempotencyKey: `WEB-RECEIPT-${purchaseNo}-${bookId}`,
        }),
      }
    );
    showToast(result.message);
    await Promise.all([loadAdmin(), loadBooks()]);
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
    button.textContent = "登记全部到货";
  }
}

async function shipOrder(orderNo, button) {
  button.disabled = true;
  button.textContent = "发货中…";
  try {
    const result = await api(`/api/orders/${encodeURIComponent(orderNo)}/ship`, {
      method: "POST",
      body: "{}",
    });
    showToast(`${result.message}，本批 ${result.shippedThisTime} 本`);
    await Promise.all([loadAdmin(), loadBooks()]);
  } catch (error) {
    showToast(error.message, true);
    button.disabled = false;
    button.textContent = "发货";
  }
}

async function api(path, options = {}) {
  const method = (options.method || "GET").toUpperCase();
  const headers = { "Content-Type": "application/json", ...(options.headers || {}) };
  if (!["GET", "HEAD", "OPTIONS"].includes(method)
      && !options.skipCsrf
      && state.auth?.csrfToken) {
    headers["X-CSRF-Token"] = state.auth.csrfToken;
  }
  const response = await fetch(path, {
    credentials: "same-origin",
    ...options,
    method,
    headers,
  });
  let payload;
  try {
    payload = await response.json();
  } catch {
    throw new Error(`服务响应异常（HTTP ${response.status}）`);
  }
  if (!response.ok) {
    if (response.status === 401 && !path.includes("/login")) {
      setLoggedOutState();
    }
    throw new Error(payload.error || `请求失败（HTTP ${response.status}）`);
  }
  return payload;
}

function markConnection(online) {
  elements.connection.classList.toggle("online", online);
  elements.connection.classList.toggle("offline", !online);
  elements.connection.innerHTML = `<i></i> ${online ? "数据库已连接" : "连接异常"}`;
}

function showToast(message, isError = false) {
  elements.toast.textContent = message;
  elements.toast.classList.toggle("error", isError);
  elements.toast.classList.add("show");
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => elements.toast.classList.remove("show"), 3400);
}

function discountPercent(rate) {
  return `${Math.round(Number(rate) * 100) / 10} 折`;
}

function money(value) {
  return Number(value || 0).toFixed(2);
}

function shortTitle(title) {
  return title.length > 8 ? `${title.slice(0, 8)}…` : title;
}

function formatDate(value) {
  if (!value) return "—";
  return new Intl.DateTimeFormat("zh-CN", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}

function statusLabel(status) {
  return {
    CREATED: "待确认",
    CONFIRMED: "待发货",
    PARTIALLY_SHIPPED: "部分发货",
    SHIPPED: "已发货",
    COMPLETED: "已完成",
    CANCELLED: "已取消",
    DRAFT: "草稿",
    ORDERED: "采购中",
    PARTIALLY_RECEIVED: "部分到货",
    RECEIVED: "已到货",
  }[status] || status;
}

function paymentStatusLabel(status) {
  return {
    UNPAID: "待付款",
    PARTIALLY_PAID: "部分付款",
    PAID: "已付款",
    REFUNDED: "已退款",
  }[status] || status;
}

function escapeHtml(value) {
  return String(value ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#039;");
}
