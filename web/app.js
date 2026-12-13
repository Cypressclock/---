const state = {
  books: [],
  auth: null,
  profile: null,
  addresses: [],
  cart: new Map(),
  authKind: "customer",
  view: "shop",
  supplierBooks: [],
  creditPolicies: [],
};

const coverColors = ["#315675", "#985442", "#5c735f", "#8c6a3d", "#5d536f", "#7c4b4d"];

let coverUpload = null;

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
  adminGate: document.querySelector("#adminGate"),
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
  bookForm: document.querySelector("#bookForm"),
  bookError: document.querySelector("#bookError"),
  bookSubmit: document.querySelector("#bookSubmit"),
  bookCoverInput: document.querySelector("#bookCoverInput"),
  bookCoverPreview: document.querySelector("#bookCoverPreview"),
  bookCoverUrl: document.querySelector("#bookCoverUrl"),
  clearCover: document.querySelector("#clearCover"),
  publisherOptions: document.querySelector("#publisherOptions"),
  seriesOptions: document.querySelector("#seriesOptions"),
  bookSupplierSelect: document.querySelector("#bookSupplierSelect"),
  shortageSupplierSelect: document.querySelector("#shortageSupplierSelect"),
  adminShortageForm: document.querySelector("#adminShortageForm"),
  customerBody: document.querySelector("#customerBody"),
  supplierCatalogSelect: document.querySelector("#supplierCatalogSelect"),
  refreshSupplierCatalog: document.querySelector("#refreshSupplierCatalog"),
  supplierBookForm: document.querySelector("#supplierBookForm"),
  supplierBookSelect: document.querySelector("#supplierBookSelect"),
  supplierBookList: document.querySelector("#supplierBookList"),
  profileDialog: document.querySelector("#profileDialog"),
  profileForm: document.querySelector("#profileForm"),
  profileError: document.querySelector("#profileError"),
  addressDialog: document.querySelector("#addressDialog"),
  addressForm: document.querySelector("#addressForm"),
  addressError: document.querySelector("#addressError"),
  addressList: document.querySelector("#addressList"),
  customerShortageDialog: document.querySelector("#customerShortageDialog"),
  customerShortageForm: document.querySelector("#customerShortageForm"),
  customerShortageError: document.querySelector("#customerShortageError"),
  customerBalanceDialog: document.querySelector("#customerBalanceDialog"),
  customerBalanceForm: document.querySelector("#customerBalanceForm"),
  customerBalanceError: document.querySelector("#customerBalanceError"),
  balanceCustomerName: document.querySelector("#balanceCustomerName"),
  customerCreditDialog: document.querySelector("#customerCreditDialog"),
  customerCreditForm: document.querySelector("#customerCreditForm"),
  customerCreditError: document.querySelector("#customerCreditError"),
  creditCustomerName: document.querySelector("#creditCustomerName"),
  creditLevelSelect: document.querySelector("#creditLevelSelect"),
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
  document.querySelectorAll("[data-close-profile]").forEach((button) => {
    button.addEventListener("click", () => elements.profileDialog.close());
  });
  document.querySelectorAll("[data-close-address]").forEach((button) => {
    button.addEventListener("click", () => elements.addressDialog.close());
  });
  document.querySelectorAll("[data-close-shortage]").forEach((button) => {
    button.addEventListener("click", () => elements.customerShortageDialog.close());
  });
  document.querySelectorAll("[data-close-balance]").forEach((button) => {
    button.addEventListener("click", () => elements.customerBalanceDialog.close());
  });
  document.querySelectorAll("[data-close-credit]").forEach((button) => {
    button.addEventListener("click", () => elements.customerCreditDialog.close());
  });
  elements.profileForm.addEventListener("submit", submitProfile);
  elements.addressForm.addEventListener("submit", submitAddress);
  elements.customerShortageForm.addEventListener("submit", submitCustomerShortage);
  elements.customerBalanceForm.addEventListener("submit", submitCustomerBalance);
  elements.customerCreditForm.addEventListener("submit", submitCustomerCredit);
  elements.adminShortageForm.addEventListener("submit", submitAdminShortage);
  elements.supplierBookForm.addEventListener("submit", submitSupplierBook);
  elements.supplierCatalogSelect.addEventListener("change", loadSupplierCatalog);
  elements.refreshSupplierCatalog.addEventListener("click", loadSupplierCatalog);

  document.querySelector("#refreshAdmin").addEventListener("click", () => loadAdmin());
  document.querySelector("#createPurchaseButton").addEventListener("click", createPurchaseOrder);
  document.querySelector("#openBookDialog").addEventListener("click", openBookDialog);
  elements.bookForm.addEventListener("submit", submitBook);
  elements.bookCoverInput.addEventListener("change", handleCoverSelection);
  elements.clearCover.addEventListener("click", clearCover);
  document.querySelectorAll("[data-jump]").forEach((button) => {
    button.addEventListener("click", () => jumpTo(button.dataset.jump));
  });
  document.addEventListener("keydown", handleShortcuts);
  document.querySelectorAll("[data-close-dialog]").forEach((button) => {
    button.addEventListener("click", () => elements.resultDialog.close());
  });
}

function handleShortcuts(event) {
  if (!event.altKey || event.ctrlKey || event.metaKey) return;
  const tag = document.activeElement?.tagName;
  if (["INPUT", "TEXTAREA", "SELECT"].includes(tag)) return;
  const key = event.key.toLowerCase();
  const shopTargets = { "1": "shopCatalog", "2": "shopOrders", "0": "pageTop" };
  const adminTargets = {
    "1": "adminInventory",
    "2": "adminOrdersSection",
    "3": "adminShortages",
    "4": "adminPurchase",
    "5": "adminSuppliers",
    "6": "adminCustomers",
    "0": "pageTop",
  };
  if (state.view === "admin") {
    if (key === "n") {
      event.preventDefault();
      openBookDialog();
      return;
    }
    if (adminTargets[key]) {
      event.preventDefault();
      jumpTo(adminTargets[key]);
    }
    return;
  }
  if (shopTargets[key]) {
    event.preventDefault();
    jumpTo(shopTargets[key]);
  }
}

function jumpTo(target) {
  if (target === "pageTop") {
    window.scrollTo({ top: 0, behavior: "smooth" });
    return;
  }
  const element = document.getElementById(target);
  if (!element) return;
  const top = element.getBoundingClientRect().top + window.scrollY - 130;
  window.scrollTo({ top: Math.max(top, 0), behavior: "smooth" });
  element.classList.add("jump-flash");
  clearTimeout(jumpTo.timer);
  jumpTo.timer = setTimeout(() => element.classList.remove("jump-flash"), 1200);
}

function openBookDialog() {
  if (!state.auth || state.auth.type !== "STAFF") {
    openAuth("staff");
    return;
  }
  elements.bookError.hidden = true;
  jumpTo("adminBook");
  setTimeout(() => elements.bookForm.querySelector("[name=isbn]").focus(), 350);
}

async function handleCoverSelection() {
  const file = elements.bookCoverInput.files?.[0];
  if (!file) {
    clearCover();
    return;
  }
  if (!file.type.startsWith("image/")) {
    showToast("请选择图片文件作为封面", true);
    clearCover();
    return;
  }
  if (file.size > 5 * 1024 * 1024) {
    showToast("封面不能超过 5MB", true);
    clearCover();
    return;
  }
  elements.clearCover.hidden = false;
  coverUpload = readFileAsDataUrl(file)
    .then(async (dataUrl) => {
      elements.bookCoverPreview.innerHTML =
        `<img src="${dataUrl}" alt="封面预览">`;
      const result = await api("/api/admin/books/cover", {
        method: "POST",
        body: JSON.stringify({ fileName: file.name, dataUrl }),
      });
      elements.bookCoverUrl.value = result.coverUrl;
      elements.bookCoverPreview.innerHTML =
        `<img src="${escapeHtml(result.coverUrl)}" alt="封面预览">`;
      return result;
    })
    .catch((error) => {
      showToast(error.message, true);
      clearCover();
      throw error;
    });
  try {
    await coverUpload;
  } catch {
    // The error is already shown next to the form.
  }
}

function clearCover() {
  coverUpload = null;
  elements.bookCoverUrl.value = "";
  elements.bookCoverInput.value = "";
  elements.bookCoverPreview.innerHTML = "<span>＋</span><small>上传封面</small>";
  elements.clearCover.hidden = true;
}

function readFileAsDataUrl(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () => reject(new Error("读取图片失败，请重试"));
    reader.readAsDataURL(file);
  });
}

async function submitBook(event) {
  event.preventDefault();
  elements.bookError.hidden = true;
  elements.bookSubmit.disabled = true;
  if (coverUpload) {
    try {
      await coverUpload;
    } catch {
      elements.bookSubmit.disabled = false;
      return;
    }
  }
  const payload = Object.fromEntries(new FormData(elements.bookForm).entries());
  try {
    const result = await api("/api/admin/books", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    elements.bookForm.reset();
    clearCover();
    showToast(result.message);
    await Promise.all([loadAdmin(), loadBooks()]);
  } catch (error) {
    elements.bookError.textContent = error.message;
    elements.bookError.hidden = false;
  } finally {
    elements.bookSubmit.disabled = false;
  }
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
  updateCheckoutIdentity();
}

function setLoggedOutState() {
  state.auth = null;
  state.profile = null;
  state.addresses = [];
  elements.accountButton.textContent = "登录";
  elements.customerOrdersLogin.hidden = false;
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
    <div class="snapshot-facts">
      <span>客户 <strong>${escapeHtml(customer.displayName)}</strong></span>
      <span>${escapeHtml(customer.levelName)} · 折扣 <strong>${discountPercent(customer.discountRate)}</strong></span>
      <span>账户余额 <strong>¥${money(customer.balance)}</strong></span>
      <span>信用规则 <strong>${creditText}</strong></span>
    </div>
    <div class="snapshot-actions">
      <button type="button" class="small-button" data-edit-profile>修改资料</button>
      <button type="button" class="small-button" data-manage-address>地址管理</button>
      <button type="button" class="small-button primary" data-request-book>缺书询价</button>
    </div>
  `;
  document.querySelector("[data-edit-profile]").addEventListener("click", openProfileDialog);
  document.querySelector("[data-manage-address]").addEventListener("click", openAddressDialog);
  document.querySelector("[data-request-book]").addEventListener("click", () => {
    elements.customerShortageForm.reset();
    elements.customerShortageError.hidden = true;
    elements.customerShortageDialog.showModal();
  });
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

function openProfileDialog() {
  const customer = state.profile;
  if (!customer) return;
  elements.profileForm.elements.displayName.value = customer.displayName || "";
  elements.profileForm.elements.phone.value = customer.phone || "";
  elements.profileForm.elements.email.value = customer.email || "";
  elements.profileError.hidden = true;
  elements.profileDialog.showModal();
}

async function submitProfile(event) {
  event.preventDefault();
  elements.profileError.hidden = true;
  const payload = Object.fromEntries(new FormData(elements.profileForm).entries());
  try {
    const profile = await api("/api/customer/profile", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    state.profile = profile;
    state.auth.displayName = profile.displayName;
    elements.accountButton.textContent = `${profile.displayName} · 退出`;
    elements.profileDialog.close();
    renderCustomerSnapshot();
    updateCheckoutIdentity();
    showToast("个人资料已更新");
  } catch (error) {
    elements.profileError.textContent = error.message;
    elements.profileError.hidden = false;
  }
}

function openAddressDialog() {
  elements.addressForm.reset();
  elements.addressForm.elements.addressId.value = "";
  elements.addressError.hidden = true;
  renderAddressList();
  elements.addressDialog.showModal();
}

function renderAddressList() {
  if (state.addresses.length === 0) {
    elements.addressList.innerHTML = '<div class="empty-state">还没有收货地址。</div>';
    return;
  }
  elements.addressList.innerHTML = state.addresses.map((address) => `
    <article class="address-card ${address.isDefault ? "default" : ""}">
      <div>
        <strong>${escapeHtml(address.receiverName)}</strong>
        <span>${escapeHtml(address.receiverPhone)}</span>
        <p>${escapeHtml(`${address.province}${address.city}${address.district || ""}${address.addressLine}`)}</p>
        ${address.isDefault ? '<span class="status">默认地址</span>' : ""}
      </div>
      <div class="address-actions">
        <button type="button" class="small-button" data-edit-address="${address.addressId}">编辑</button>
        ${address.isDefault ? "" : `<button type="button" class="small-button" data-default-address="${address.addressId}">设为默认</button>`}
        <button type="button" class="small-button danger" data-delete-address="${address.addressId}">删除</button>
      </div>
    </article>
  `).join("");
  document.querySelectorAll("[data-edit-address]").forEach((button) => {
    button.addEventListener("click", () => editAddress(Number(button.dataset.editAddress)));
  });
  document.querySelectorAll("[data-default-address]").forEach((button) => {
    button.addEventListener("click", () => setDefaultAddress(Number(button.dataset.defaultAddress)));
  });
  document.querySelectorAll("[data-delete-address]").forEach((button) => {
    button.addEventListener("click", () => deleteAddress(Number(button.dataset.deleteAddress)));
  });
}

function editAddress(addressId) {
  const address = state.addresses.find((item) => item.addressId === addressId);
  if (!address) return;
  const form = elements.addressForm;
  form.elements.addressId.value = address.addressId;
  form.elements.receiverName.value = address.receiverName || "";
  form.elements.receiverPhone.value = address.receiverPhone || "";
  form.elements.province.value = address.province || "";
  form.elements.city.value = address.city || "";
  form.elements.district.value = address.district || "";
  form.elements.addressLine.value = address.addressLine || "";
  form.elements.isDefault.checked = address.isDefault;
  elements.addressError.hidden = true;
}

async function submitAddress(event) {
  event.preventDefault();
  elements.addressError.hidden = true;
  const payload = Object.fromEntries(new FormData(elements.addressForm).entries());
  payload.isDefault = elements.addressForm.elements.isDefault.checked;
  try {
    state.addresses = await api("/api/customer/addresses", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    elements.addressForm.reset();
    elements.addressForm.elements.addressId.value = "";
    renderAddressOptions();
    renderAddressList();
    showToast("收货地址已保存");
  } catch (error) {
    elements.addressError.textContent = error.message;
    elements.addressError.hidden = false;
  }
}

async function setDefaultAddress(addressId) {
  try {
    state.addresses = await api(`/api/customer/addresses/${addressId}/default`, {
      method: "POST",
      body: "{}",
    });
    renderAddressOptions();
    renderAddressList();
    showToast("默认地址已更新");
  } catch (error) {
    showToast(error.message, true);
  }
}

async function deleteAddress(addressId) {
  if (!window.confirm("确定删除这个收货地址吗？")) return;
  try {
    state.addresses = await api(`/api/customer/addresses/${addressId}/delete`, {
      method: "POST",
      body: "{}",
    });
    renderAddressOptions();
    renderAddressList();
    showToast("收货地址已删除");
  } catch (error) {
    showToast(error.message, true);
  }
}

async function submitCustomerShortage(event) {
  event.preventDefault();
  elements.customerShortageError.hidden = true;
  const payload = Object.fromEntries(new FormData(elements.customerShortageForm).entries());
  try {
    const result = await api("/api/customer/shortages", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    elements.customerShortageDialog.close();
    elements.customerShortageForm.reset();
    showToast(result.message);
  } catch (error) {
    elements.customerShortageError.textContent = error.message;
    elements.customerShortageError.hidden = false;
  }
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

async function loadBooks() {
  elements.bookGrid.innerHTML = '<div class="loading-state">正在从数据库读取图书目录…</div>';
  const query = elements.search.value.trim();
  try {
    state.books = await api(`/api/books?q=${encodeURIComponent(query)}`);
    renderBooks();
    renderSupplierBookOptions();
    markConnection(true);
  } catch (error) {
    elements.bookGrid.innerHTML = `<div class="empty-state">${escapeHtml(error.message)}</div>`;
    markConnection(false);
    throw error;
  }
}

function renderBooks() {
  elements.resultText.textContent = `共 ${state.books.length} 本符合条件的图书`;
  if (state.books.length === 0) {
    elements.bookGrid.innerHTML =
      '<div class="empty-state">没有找到图书。试试书名、作者、出版社或关键词。</div>';
    return;
  }

  elements.bookGrid.innerHTML = state.books.map((book) => {
    const stockClass = book.available <= 3 ? "stock low" : "stock";
    const stockText = book.available > 0
      ? `可用 ${book.available} 本`
      : "暂时缺货，可预订";
    const keywords = (book.keywords || "").split(",").filter(Boolean).slice(0, 2);
    const cover = book.coverUrl
      ? `<div class="book-cover has-image">
           <img src="${escapeHtml(book.coverUrl)}" alt="${escapeHtml(book.title)}封面">
         </div>`
      : `<div class="book-cover" style="--cover:${coverColors[book.coverTone % coverColors.length]}">
           <strong>${escapeHtml(shortTitle(book.title))}</strong>
           <small>${escapeHtml(book.publisher || "")}</small>
         </div>`;
    return `
      <article class="book-item">
        ${cover}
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
                    aria-label="将《${escapeHtml(book.title)}》加入购物车">+</button>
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
  const current = state.cart.get(bookId) || { book, quantity: 0 };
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
          <button data-increase="${book.bookId}" aria-label="增加数量">+</button>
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
  item.quantity += delta;
  if (item.quantity <= 0) state.cart.delete(bookId);
  updateCart();
}

function updateCartSummary() {
  const discount = state.profile ? Number(state.profile.discountRate) : 1;
  let quantity = 0;
  let gross = 0;
  for (const { book, quantity: amount } of state.cart.values()) {
    quantity += amount;
    gross += Number(book.price) * amount;
  }
  elements.cartQuantity.textContent = String(quantity);
  elements.discountPreview.textContent = state.profile
    ? `${discountPercent(state.profile.discountRate)} · ${state.profile.levelName}`
    : "登录后计算";
  elements.cartTotal.textContent = `¥${money(gross * discount)}`;
  elements.checkoutButton.disabled =
    state.cart.size === 0
    || state.auth?.type !== "CUSTOMER"
    || !elements.checkoutAddress.value;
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
  elements.metricGrid.innerHTML = "";
  elements.inventoryBody.innerHTML = "";
  elements.adminOrders.innerHTML = "";
  elements.shortageList.innerHTML = "";
  elements.purchaseList.innerHTML = "";
}

function unlockAdmin() {
  document.querySelector("#adminView").classList.remove("locked");
  elements.adminGate.hidden = true;
}

async function loadAdmin() {
  if (!state.auth || state.auth.type !== "STAFF") {
    showAdminLocked();
    return;
  }
  unlockAdmin();
  const role = state.auth.staffRole;
  const canManageCustomers = ["ADMIN", "SALES"].includes(role);
  const canRegisterShortage = ["ADMIN", "SALES", "PURCHASE"].includes(role);
  const canEditSupplierCatalog = ["ADMIN", "PURCHASE", "CATALOG"].includes(role);
  document.querySelector("#adminCustomers").hidden = !canManageCustomers;
  document.querySelector("#adminShortageForm").hidden = !canRegisterShortage;
  document.querySelector("#supplierBookForm").hidden = !canEditSupplierCatalog;
  document.querySelector("#refreshAdmin").disabled = true;
  try {
    const [
      summary, inventory, orders, shortages, suppliers, purchases,
      publishers, series, customers, creditPolicies,
    ] = await Promise.all([
      api("/api/admin/summary"),
      api("/api/admin/inventory"),
      api("/api/admin/orders"),
      api("/api/admin/shortages"),
      api("/api/admin/suppliers"),
      api("/api/admin/purchase-orders"),
      api("/api/admin/publishers"),
      api("/api/admin/series"),
      canManageCustomers ? api("/api/admin/customers") : Promise.resolve([]),
      canManageCustomers ? api("/api/admin/credit-policies") : Promise.resolve([]),
    ]);
    renderMetrics(summary);
    renderInventory(inventory);
    renderAdminOrders(orders);
    renderShortages(shortages);
    renderSuppliers(suppliers);
    renderPurchases(purchases);
    renderPublishers(publishers);
    renderSeries(series);
    renderCustomers(customers);
    renderCreditPolicies(creditPolicies);
    renderSupplierBookOptions();
    await loadSupplierCatalog();
    markConnection(true);
  } catch (error) {
    showToast(error.message, true);
    markConnection(false);
  } finally {
    document.querySelector("#refreshAdmin").disabled = false;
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
      </span></td>
    </tr>
  `).join("");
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

function setSelectOptions(select, optionsHtml, placeholder = "") {
  const previous = select.value;
  select.innerHTML = placeholder + optionsHtml;
  if ([...select.options].some((option) => option.value === previous)) {
    select.value = previous;
  }
}

function renderSuppliers(rows) {
  const options = rows.map((supplier) =>
    `<option value="${supplier.supplierId}">${escapeHtml(supplier.supplierName)}</option>`
  ).join("");
  setSelectOptions(elements.supplierSelect, options);
  setSelectOptions(elements.supplierCatalogSelect, options);
  setSelectOptions(elements.shortageSupplierSelect, options, '<option value="">暂不指定</option>');
  setSelectOptions(elements.bookSupplierSelect, options, '<option value="">暂不关联</option>');
}

function renderPublishers(rows) {
  elements.publisherOptions.innerHTML = rows.map((publisher) =>
    `<option value="${escapeHtml(publisher.publisherName)}"></option>`
  ).join("");
}

function renderSeries(rows) {
  elements.seriesOptions.innerHTML = rows.map((series) =>
    `<option value="${escapeHtml(series.seriesName)}"></option>`
  ).join("");
}

function renderCreditPolicies(rows) {
  state.creditPolicies = rows;
  const options = rows.map((policy) => `
    <option value="${policy.creditLevel}">
      ${escapeHtml(policy.levelName)} · ${discountPercent(policy.discountRate)}
      ${policy.allowCredit ? ` · 额度 ${policy.creditLimit == null ? "不限" : `¥${money(policy.creditLimit)}`}` : " · 不可透支"}
    </option>
  `).join("");
  setSelectOptions(elements.creditLevelSelect, options);
}

function renderCustomers(rows) {
  if (rows.length === 0) {
    elements.customerBody.innerHTML = '<tr><td colspan="6">暂无顾客。</td></tr>';
    return;
  }
  elements.customerBody.innerHTML = rows.map((customer) => `
    <tr>
      <td>${escapeHtml(customer.displayName)}</td>
      <td><code>${escapeHtml(customer.loginName)}</code></td>
      <td>${escapeHtml(customer.levelName)}</td>
      <td>¥${money(customer.balance)}</td>
      <td><span class="status">${escapeHtml(customer.status)}</span></td>
      <td class="table-actions">
        <button type="button" class="small-button" data-receive-customer="${customer.customerId}"
                data-customer-name="${escapeHtml(customer.displayName)}">收款</button>
        <button type="button" class="small-button" data-credit-customer="${customer.customerId}"
                data-credit-level="${customer.creditLevel}"
                data-customer-name="${escapeHtml(customer.displayName)}">调级</button>
      </td>
    </tr>
  `).join("");
  document.querySelectorAll("[data-receive-customer]").forEach((button) => {
    button.addEventListener("click", () => openCustomerBalance(button));
  });
  document.querySelectorAll("[data-credit-customer]").forEach((button) => {
    button.addEventListener("click", () => openCustomerCredit(button));
  });
}

function openCustomerBalance(button) {
  const form = elements.customerBalanceForm;
  form.reset();
  form.elements.customerId.value = button.dataset.receiveCustomer;
  form.elements.amount.value = "";
  elements.balanceCustomerName.textContent = `顾客：${button.dataset.customerName}`;
  elements.customerBalanceError.hidden = true;
  elements.customerBalanceDialog.showModal();
}

function openCustomerCredit(button) {
  const form = elements.customerCreditForm;
  form.reset();
  form.elements.customerId.value = button.dataset.creditCustomer;
  form.elements.creditLevel.value = button.dataset.creditLevel || "";
  elements.creditCustomerName.textContent = `顾客：${button.dataset.customerName}`;
  elements.customerCreditError.hidden = true;
  elements.customerCreditDialog.showModal();
}

async function submitCustomerBalance(event) {
  event.preventDefault();
  elements.customerBalanceError.hidden = true;
  const payload = Object.fromEntries(new FormData(elements.customerBalanceForm).entries());
  const customerId = payload.customerId;
  delete payload.customerId;
  try {
    const result = await api(`/api/admin/customers/${customerId}/balance`, {
      method: "POST",
      body: JSON.stringify(payload),
    });
    elements.customerBalanceDialog.close();
    showToast(`${result.message}，余额 ¥${money(result.balanceAfter)}`);
    await loadAdmin();
  } catch (error) {
    elements.customerBalanceError.textContent = error.message;
    elements.customerBalanceError.hidden = false;
  }
}

async function submitCustomerCredit(event) {
  event.preventDefault();
  elements.customerCreditError.hidden = true;
  const payload = Object.fromEntries(new FormData(elements.customerCreditForm).entries());
  const customerId = payload.customerId;
  delete payload.customerId;
  payload.creditLevel = Number(payload.creditLevel);
  try {
    const profile = await api(`/api/admin/customers/${customerId}/credit`, {
      method: "POST",
      body: JSON.stringify(payload),
    });
    elements.customerCreditDialog.close();
    showToast(`信用等级已调整为 ${profile.levelName}`);
    await loadAdmin();
  } catch (error) {
    elements.customerCreditError.textContent = error.message;
    elements.customerCreditError.hidden = false;
  }
}

function renderSupplierBookOptions() {
  const options = state.books.map((book) =>
    `<option value="${book.bookId}">${escapeHtml(book.title)} · ${escapeHtml(book.isbn)}</option>`
  ).join("");
  setSelectOptions(elements.supplierBookSelect, options);
}

async function loadSupplierCatalog() {
  const supplierId = Number(elements.supplierCatalogSelect.value);
  if (!supplierId) {
    elements.supplierBookList.innerHTML = '<div class="empty-state">请选择供应商。</div>';
    return;
  }
  try {
    const rows = await api(`/api/admin/supplier-books?supplierId=${supplierId}`);
    state.supplierBooks = Array.isArray(rows) ? rows : [];
    renderSupplierBooks(state.supplierBooks);
  } catch (error) {
    showToast(error.message, true);
  }
}

function renderSupplierBooks(rows) {
  if (rows.length === 0) {
    elements.supplierBookList.innerHTML =
      '<div class="empty-state">该供应商还没有维护供书目录。</div>';
    return;
  }
  elements.supplierBookList.innerHTML = rows.map((row) => `
    <article class="supplier-book-card ${row.isActive ? "" : "inactive"}">
      <div>
        <strong>${escapeHtml(row.title)}</strong>
        <span>${escapeHtml(row.isbn)} · 供货价 ¥${money(row.purchasePrice || 0)} ·
          到货 ${row.leadTimeDays == null ? "—" : `${row.leadTimeDays} 天`}</span>
        ${row.supplierBookCode ? `<code>${escapeHtml(row.supplierBookCode)}</code>` : ""}
      </div>
      <div class="table-actions">
        <button type="button" class="small-button" data-edit-supplier-book="${row.bookId}">编辑</button>
        <button type="button" class="small-button ${row.isActive ? "danger" : ""}"
                data-toggle-supplier-book="${row.bookId}">
          ${row.isActive ? "停用" : "启用"}
        </button>
      </div>
    </article>
  `).join("");
  document.querySelectorAll("[data-edit-supplier-book]").forEach((button) => {
    button.addEventListener("click", () => editSupplierBook(Number(button.dataset.editSupplierBook)));
  });
  document.querySelectorAll("[data-toggle-supplier-book]").forEach((button) => {
    button.addEventListener("click", () => toggleSupplierBook(Number(button.dataset.toggleSupplierBook)));
  });
}

function editSupplierBook(bookId) {
  const row = state.supplierBooks.find((item) => item.bookId === bookId);
  if (!row) return;
  const form = elements.supplierBookForm;
  if (![...elements.supplierBookSelect.options].some((option) => Number(option.value) === bookId)) {
    elements.supplierBookSelect.insertAdjacentHTML(
      "beforeend",
      `<option value="${bookId}">${escapeHtml(row.title)} · ${escapeHtml(row.isbn)}</option>`
    );
  }
  form.elements.bookId.value = String(bookId);
  form.elements.supplierBookCode.value = row.supplierBookCode || "";
  form.elements.purchasePrice.value = row.purchasePrice ?? "";
  form.elements.leadTimeDays.value = row.leadTimeDays ?? 3;
  form.elements.isActive.checked = row.isActive;
}

async function toggleSupplierBook(bookId) {
  const row = state.supplierBooks.find((item) => item.bookId === bookId);
  if (!row) return;
  try {
    const result = await api("/api/admin/supplier-books", {
      method: "POST",
      body: JSON.stringify({
        supplierId: Number(elements.supplierCatalogSelect.value),
        bookId,
        supplierBookCode: row.supplierBookCode,
        purchasePrice: row.purchasePrice,
        leadTimeDays: row.leadTimeDays,
        isActive: !row.isActive,
      }),
    });
    showToast(result.message);
    await loadSupplierCatalog();
  } catch (error) {
    showToast(error.message, true);
  }
}

async function submitSupplierBook(event) {
  event.preventDefault();
  const payload = Object.fromEntries(new FormData(elements.supplierBookForm).entries());
  payload.supplierId = Number(elements.supplierCatalogSelect.value);
  payload.bookId = Number(payload.bookId);
  payload.isActive = elements.supplierBookForm.elements.isActive.checked;
  try {
    const result = await api("/api/admin/supplier-books", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    showToast(result.message);
    elements.supplierBookForm.reset();
    elements.supplierBookForm.elements.leadTimeDays.value = "3";
    elements.supplierBookForm.elements.isActive.checked = true;
    await loadSupplierCatalog();
  } catch (error) {
    showToast(error.message, true);
  }
}

async function submitAdminShortage(event) {
  event.preventDefault();
  const payload = Object.fromEntries(new FormData(elements.adminShortageForm).entries());
  if (!payload.supplierId) delete payload.supplierId;
  else payload.supplierId = Number(payload.supplierId);
  payload.quantity = Number(payload.quantity);
  try {
    const result = await api("/api/admin/shortages", {
      method: "POST",
      body: JSON.stringify(payload),
    });
    elements.adminShortageForm.reset();
    elements.adminShortageForm.elements.quantity.value = "1";
    showToast(result.message);
    await loadAdmin();
  } catch (error) {
    showToast(error.message, true);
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
