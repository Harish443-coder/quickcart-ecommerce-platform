const state = {
    token: localStorage.getItem("qc_token") || null,
    user: JSON.parse(localStorage.getItem("qc_user") || "null"),
    page: 0,
    size: 8,
    totalPages: 0,
    categoryId: "",
    keyword: "",
    minPrice: "",
    maxPrice: "",
    inStockOnly: false,
    sortBy: "createdAt",
    sortDir: "desc",
    categories: [],
    wishlistIds: new Set(),
    savedAddresses: [],
    checkoutIdempotencyKey: null
};

// Neutral inline SVG fallback (no external network dependency, no brand logo)
const FALLBACK_PRODUCT_SVG =
    "data:image/svg+xml;utf8," +
    encodeURIComponent(
        `<svg xmlns="http://www.w3.org/2000/svg" width="400" height="260" viewBox="0 0 400 260">` +
        `<rect width="400" height="260" fill="#f1f5f9"/>` +
        `<rect x="155" y="85" width="90" height="90" rx="14" fill="#cbd5e1"/>` +
        `<circle cx="182" cy="115" r="9" fill="#94a3b8"/>` +
        `<path d="M168 158l24-26 18 18 12-13 15 21H168z" fill="#64748b"/>` +
        `</svg>`
    );

// =========================================================
// CORE UTILITIES & API CLIENT
// =========================================================
function escapeHtml(value) {
    if (value === null || value === undefined) return "";
    return String(value)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}

function formatINR(amount) {
    const num = Number(amount || 0);
    return "₹" + num.toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

let toastTimeoutId = null;
function showToast(message, type = "info") {
    const banner = document.getElementById("toastBanner");
    banner.textContent = message;
    banner.className = `toast ${type}`;
    clearTimeout(toastTimeoutId);
    toastTimeoutId = setTimeout(() => banner.classList.add("hidden"), 3400);
}

async function apiFetch(url, options = {}) {
    const headers = { ...(options.headers || {}) };
    if (options.body && !headers["Content-Type"]) {
        headers["Content-Type"] = "application/json";
    }
    if (state.token) {
        headers["Authorization"] = `Bearer ${state.token}`;
    }

    const response = await fetch(url, { ...options, headers });
    if (response.status === 204) return null;

    const payload = await response.json().catch(() => ({}));
    if (!response.ok) {
        if (response.status === 401 && state.token) {
            clearSession();
        }
        const errMsg = payload.message || payload.error || `Request failed (${response.status})`;
        throw new Error(errMsg);
    }
    return payload;
}

// Reusable Confirmation Dialog
let pendingConfirmAction = null;
function openConfirmDialog({ title, message, confirmLabel = "Confirm", onConfirm }) {
    document.getElementById("confirmModalTitle").textContent = title;
    document.getElementById("confirmModalMessage").textContent = message;
    const proceedBtn = document.getElementById("confirmProceedBtn");
    proceedBtn.textContent = confirmLabel;
    pendingConfirmAction = onConfirm;
    document.getElementById("confirmModal").classList.remove("hidden");
}

function closeConfirmDialog() {
    document.getElementById("confirmModal").classList.add("hidden");
    pendingConfirmAction = null;
}

// =========================================================
// SESSION & VIEW NAVIGATION
// =========================================================
function saveSession(authResponse) {
    state.token = authResponse.token;
    state.user = authResponse.user;
    localStorage.setItem("qc_token", state.token);
    localStorage.setItem("qc_user", JSON.stringify(state.user));
    syncAuthNavigation();
}

function clearSession() {
    state.token = null;
    state.user = null;
    state.wishlistIds.clear();
    state.savedAddresses = [];
    localStorage.removeItem("qc_token");
    localStorage.removeItem("qc_user");
    syncAuthNavigation();
    updateCartBadge(0);
    updateWishlistBadge(0);
    switchMainView("storefront");
}

function syncAuthNavigation() {
    const isLoggedIn = Boolean(state.token && state.user);
    document.getElementById("guestNavGroup").classList.toggle("hidden", isLoggedIn);
    document.getElementById("userNavGroup").classList.toggle("hidden", !isLoggedIn);
    document.getElementById("navWishlistBtn").classList.toggle("hidden", !isLoggedIn);
    document.getElementById("navAccountBtn").classList.toggle("hidden", !isLoggedIn);

    const adminBtn = document.getElementById("navAdminBtn");
    if (isLoggedIn && state.user.role === "ADMIN") {
        adminBtn.classList.remove("hidden");
    } else {
        adminBtn.classList.add("hidden");
    }

    if (isLoggedIn) {
        document.getElementById("navUserName").textContent = state.user.fullName;
        populateProfileForm();
    }
}

function switchMainView(viewName) {
    document.getElementById("storefrontView").classList.toggle("hidden", viewName !== "storefront");
    document.getElementById("accountView").classList.toggle("hidden", viewName !== "account");
    document.getElementById("adminView").classList.toggle("hidden", viewName !== "admin");

    document.getElementById("navShopBtn").classList.toggle("active", viewName === "storefront");
    document.getElementById("navAccountBtn").classList.toggle("active", viewName === "account");

    if (viewName === "account") {
        openAccountTab("orders");
    } else if (viewName === "admin" && typeof window.initAdminConsole === "function") {
        window.initAdminConsole();
    }
}

function openAccountTab(tabName) {
    document.querySelectorAll("[data-account-tab]").forEach((btn) => {
        btn.classList.toggle("active", btn.dataset.accountTab === tabName);
    });
    document.querySelectorAll(".account-panel").forEach((panel) => {
        panel.classList.toggle("hidden", panel.id !== `accountTab-${tabName}`);
    });

    if (tabName === "orders") loadCustomerOrders();
    if (tabName === "wishlist") loadCustomerWishlist();
    if (tabName === "addresses") loadCustomerAddresses();
    if (tabName === "profile") populateProfileForm();
}

// =========================================================
// CATALOG, FILTERS & PRODUCT DETAILS
// =========================================================
async function loadCategories() {
    try {
        const categories = await apiFetch("/api/categories");
        state.categories = categories;

        const filterSelect = document.getElementById("categoryFilterSelect");
        filterSelect.innerHTML =
            `<option value="">All Categories</option>` +
            categories.map((c) => `<option value="${c.id}">${escapeHtml(c.name)}</option>`).join("");

        const pillBar = document.getElementById("categoryPillBar");
        pillBar.innerHTML =
            `<button type="button" class="category-pill ${state.categoryId === "" ? "active" : ""}" data-pill-cat="">All Products</button>` +
            categories
                .map(
                    (c) =>
                        `<button type="button" class="category-pill ${String(state.categoryId) === String(c.id) ? "active" : ""}" data-pill-cat="${c.id}">` +
                        `${escapeHtml(c.name)} (${c.productCount})</button>`
                )
                .join("");
    } catch (err) {
        showToast(err.message, "error");
    }
}

function renderCatalogSkeletons() {
    const grid = document.getElementById("catalogProductGrid");
    grid.innerHTML = Array.from({ length: 4 })
        .map(() => `<div class="skeleton-card"></div>`)
        .join("");
}

async function loadProducts() {
    renderCatalogSkeletons();
    const params = new URLSearchParams({
        page: state.page,
        size: state.size,
        sortBy: state.sortBy,
        sortDir: state.sortDir,
        inStockOnly: state.inStockOnly
    });
    if (state.categoryId) params.set("categoryId", state.categoryId);
    if (state.keyword) params.set("keyword", state.keyword);
    if (state.minPrice !== "") params.set("minPrice", state.minPrice);
    if (state.maxPrice !== "") params.set("maxPrice", state.maxPrice);

    try {
        const pageData = await apiFetch(`/api/products?${params.toString()}`);
        state.totalPages = pageData.totalPages;
        document.getElementById("catalogResultMeta").textContent =
            `Showing ${pageData.numberOfElements} of ${pageData.totalElements} items`;
        renderProductGrid(pageData.content || []);
        renderCatalogPagination(pageData);
    } catch (err) {
        document.getElementById("catalogProductGrid").innerHTML =
            `<div class="empty-state">${escapeHtml(err.message)}</div>`;
    }
}

function renderProductGrid(products) {
    const grid = document.getElementById("catalogProductGrid");
    if (!products.length) {
        grid.innerHTML = `
            <div class="empty-state" style="grid-column: 1 / -1;">
                <h3>No matching products found</h3>
                <p>Try clearing your price range or keyword filters to view all catalog items.</p>
            </div>`;
        return;
    }

    grid.innerHTML = products
        .map((p) => {
            const imgSrc = p.imageUrl ? escapeHtml(p.imageUrl) : FALLBACK_PRODUCT_SVG;
            const isSaved = state.wishlistIds.has(p.id);
            let stockClass = "";
            let stockText = `${p.stockQuantity} in stock`;
            if (!p.inStock) {
                stockClass = "out";
                stockText = "Out of Stock";
            } else if (p.lowStock) {
                stockClass = "low";
                stockText = `Only ${p.stockQuantity} left`;
            }

            return `
                <article class="product-card">
                    <div class="product-media" data-view-product="${p.id}">
                        <img src="${imgSrc}" alt="${escapeHtml(p.name)}" onerror="this.src='${FALLBACK_PRODUCT_SVG}'" />
                        <button type="button"
                                class="wishlist-icon-btn ${isSaved ? "saved" : ""}"
                                data-toggle-wishlist="${p.id}"
                                title="${isSaved ? "Remove from Wishlist" : "Save to Wishlist"}">
                            ${isSaved ? "&hearts;" : "&#9825;"}
                        </button>
                    </div>
                    <div class="product-body">
                        <span class="product-cat-label">${escapeHtml(p.categoryName)}</span>
                        <h3 class="product-name" data-view-product="${p.id}">${escapeHtml(p.name)}</h3>
                        <p class="product-summary">${escapeHtml(p.description || "Engineered for dependable everyday performance.")}</p>
                        <div class="product-price-row">
                            <span class="product-price">${formatINR(p.price)}</span>
                            <span class="stock-badge ${stockClass}">${stockText}</span>
                        </div>
                        <div class="card-actions">
                            <button type="button"
                                    class="btn btn-primary"
                                    data-add-cart="${p.id}"
                                    ${p.inStock ? "" : "disabled"}>
                                ${p.inStock ? "Add to Cart" : "Sold Out"}
                            </button>
                            <button type="button" class="btn btn-outline" data-view-product="${p.id}">Details</button>
                        </div>
                    </div>
                </article>`;
        })
        .join("");
}

function renderCatalogPagination(pageData) {
    const container = document.getElementById("catalogPagination");
    if (pageData.totalPages <= 1) {
        container.innerHTML = "";
        return;
    }
    container.innerHTML = `
        <button type="button" class="btn btn-outline" id="pagePrevBtn" ${pageData.first ? "disabled" : ""}>Previous</button>
        <span class="muted-text">Page ${pageData.number + 1} of ${pageData.totalPages}</span>
        <button type="button" class="btn btn-outline" id="pageNextBtn" ${pageData.last ? "disabled" : ""}>Next</button>
    `;
    document.getElementById("pagePrevBtn")?.addEventListener("click", () => {
        state.page--;
        loadProducts();
    });
    document.getElementById("pageNextBtn")?.addEventListener("click", () => {
        state.page++;
        loadProducts();
    });
}

async function openProductDetailModal(productId) {
    const modal = document.getElementById("productDetailModal");
    const body = document.getElementById("productDetailBody");
    body.innerHTML = "<p class='muted-text'>Loading product specifications...</p>";
    modal.classList.remove("hidden");

    try {
        const p = await apiFetch(`/api/products/${productId}`);
        document.getElementById("detailModalTitle").textContent = p.name;
        const imgSrc = p.imageUrl ? escapeHtml(p.imageUrl) : FALLBACK_PRODUCT_SVG;
        const isSaved = state.wishlistIds.has(p.id);

        body.innerHTML = `
            <div class="detail-grid">
                <img src="${imgSrc}" alt="${escapeHtml(p.name)}" onerror="this.src='${FALLBACK_PRODUCT_SVG}'" />
                <div class="form-stack">
                    <span class="product-cat-label">${escapeHtml(p.categoryName)}</span>
                    <div style="font-size:1.5rem; font-weight:800;">${formatINR(p.price)}</div>
                    <div>
                        <span class="stock-badge ${!p.inStock ? "out" : p.lowStock ? "low" : ""}">
                            ${!p.inStock ? "Out of Stock" : `${p.stockQuantity} units available`}
                        </span>
                    </div>
                    <p style="color:var(--slate-700); font-size:0.93rem;">
                        ${escapeHtml(p.description || "No extended specification provided.")}
                    </p>
                    <div style="display:flex; gap:0.75rem; flex-wrap:wrap; margin-top:0.5rem;">
                        <button type="button" class="btn btn-primary" id="detailAddCartBtn" ${p.inStock ? "" : "disabled"}>
                            ${p.inStock ? "Add to Cart" : "Sold Out"}
                        </button>
                        <button type="button" class="btn btn-outline" id="detailWishlistBtn">
                            ${isSaved ? "Saved in Wishlist" : "Save to Wishlist"}
                        </button>
                    </div>
                </div>
            </div>
        `;

        document.getElementById("detailAddCartBtn")?.addEventListener("click", async () => {
            await addToCart(p.id);
            modal.classList.add("hidden");
        });
        document.getElementById("detailWishlistBtn")?.addEventListener("click", async () => {
            await toggleWishlist(p.id);
            openProductDetailModal(p.id);
        });
    } catch (err) {
        body.innerHTML = `<p class="empty-state">${escapeHtml(err.message)}</p>`;
    }
}

// =========================================================
// WISHLIST
// =========================================================
function updateWishlistBadge(count) {
    document.getElementById("wishlistBadge").textContent = count;
}

async function syncWishlistIds() {
    if (!state.token) return;
    try {
        const ids = await apiFetch("/api/wishlist/ids");
        state.wishlistIds = new Set(ids);
        updateWishlistBadge(state.wishlistIds.size);
    } catch (_) {
        // Non-blocking background sync
    }
}

async function toggleWishlist(productId) {
    if (!state.token) {
        openAuthModal("login");
        showToast("Sign in to save items to your wishlist.");
        return;
    }
    const id = Number(productId);
    try {
        if (state.wishlistIds.has(id)) {
            await apiFetch(`/api/wishlist/${id}`, { method: "DELETE" });
            state.wishlistIds.delete(id);
            showToast("Removed from wishlist.");
        } else {
            await apiFetch("/api/wishlist", {
                method: "POST",
                body: JSON.stringify({ productId: id })
            });
            state.wishlistIds.add(id);
            showToast("Saved to wishlist!", "success");
        }
        updateWishlistBadge(state.wishlistIds.size);
        await loadProducts();
    } catch (err) {
        showToast(err.message, "error");
    }
}

async function loadCustomerWishlist() {
    const grid = document.getElementById("customerWishlistGrid");
    grid.innerHTML = "<p class='muted-text'>Loading saved items...</p>";
    try {
        const items = await apiFetch("/api/wishlist");
        state.wishlistIds = new Set(items.map((w) => w.product.id));
        updateWishlistBadge(items.length);

        if (!items.length) {
            grid.innerHTML = `
                <div class="empty-state" style="grid-column: 1 / -1;">
                    <h3>Your wishlist is empty</h3>
                    <p>Tap the heart icon on any product in the catalog to save it here.</p>
                </div>`;
            return;
        }

        grid.innerHTML = items
            .map((w) => {
                const p = w.product;
                const imgSrc = p.imageUrl ? escapeHtml(p.imageUrl) : FALLBACK_PRODUCT_SVG;
                return `
                    <article class="product-card">
                        <div class="product-media" data-view-product="${p.id}">
                            <img src="${imgSrc}" alt="${escapeHtml(p.name)}" onerror="this.src='${FALLBACK_PRODUCT_SVG}'" />
                        </div>
                        <div class="product-body">
                            <span class="product-cat-label">${escapeHtml(p.categoryName)}</span>
                            <h3 class="product-name">${escapeHtml(p.name)}</h3>
                            <div class="product-price-row">
                                <span class="product-price">${formatINR(p.price)}</span>
                                <span class="stock-badge ${p.inStock ? "" : "out"}">${p.inStock ? "In Stock" : "Out of Stock"}</span>
                            </div>
                            <div class="card-actions">
                                <button type="button" class="btn btn-primary" data-move-wishlist="${p.id}" ${p.inStock ? "" : "disabled"}>
                                    Move to Cart
                                </button>
                                <button type="button" class="btn btn-danger" data-remove-wishlist="${p.id}">Remove</button>
                            </div>
                        </div>
                    </article>`;
            })
            .join("");
    } catch (err) {
        grid.innerHTML = `<div class="empty-state">${escapeHtml(err.message)}</div>`;
    }
}

// =========================================================
// SHOPPING CART & IDEMPOTENT SIMULATED CHECKOUT
// =========================================================
function updateCartBadge(count) {
    document.getElementById("cartCountBadge").textContent = count;
}

async function openCartDrawer() {
    if (!state.token) {
        openAuthModal("login");
        showToast("Please sign in to access your shopping cart.");
        return;
    }
    if (!state.checkoutIdempotencyKey && window.crypto?.randomUUID) {
        state.checkoutIdempotencyKey = crypto.randomUUID();
    }
    document.getElementById("cartDrawer").classList.add("open");
    document.getElementById("drawerBackdrop").classList.remove("hidden");
    await Promise.all([loadCart(), populateCheckoutAddressDropdown()]);
}

function closeCartDrawer() {
    document.getElementById("cartDrawer").classList.remove("open");
    document.getElementById("drawerBackdrop").classList.add("hidden");
}

async function loadCart() {
    if (!state.token) return;
    try {
        const cart = await apiFetch("/api/cart");
        renderCartDrawer(cart);
    } catch (err) {
        showToast(err.message, "error");
    }
}

function renderCartDrawer(cart) {
    updateCartBadge(cart.totalItems || 0);
    document.getElementById("drawerGrandTotal").textContent = formatINR(cart.grandTotal);
    const list = document.getElementById("cartDrawerItems");
    const checkoutBtn = document.getElementById("confirmCheckoutBtn");

    if (!cart.items || !cart.items.length) {
        list.innerHTML = `<div class="empty-state">Your shopping cart is empty.</div>`;
        checkoutBtn.disabled = true;
        return;
    }

    checkoutBtn.disabled = false;
    list.innerHTML = cart.items
        .map(
            (item) => `
            <div class="cart-row">
                <div>
                    <strong>${escapeHtml(item.productName)}</strong>
                    <div class="muted-text">${formatINR(item.unitPrice)} &times; ${item.quantity} = <strong>${formatINR(item.lineTotal)}</strong></div>
                    <div class="qty-stepper">
                        <button type="button" data-cart-qty="${item.itemId}" data-next-qty="${item.quantity - 1}">-</button>
                        <span>${item.quantity}</span>
                        <button type="button" data-cart-qty="${item.itemId}" data-next-qty="${item.quantity + 1}">+</button>
                    </div>
                </div>
                <button type="button" class="btn btn-sm btn-danger" data-cart-remove="${item.itemId}">Remove</button>
            </div>`
        )
        .join("");
}

async function addToCart(productId) {
    if (!state.token) {
        openAuthModal("login");
        showToast("Please sign in to add products to your cart.");
        return;
    }
    try {
        const cart = await apiFetch("/api/cart/items", {
            method: "POST",
            body: JSON.stringify({ productId: Number(productId), quantity: 1 })
        });
        updateCartBadge(cart.totalItems);
        showToast("Added to shopping cart!", "success");
    } catch (err) {
        showToast(err.message, "error");
    }
}

async function updateCartItemQuantity(itemId, nextQty) {
    try {
        const cart =
            nextQty <= 0
                ? await apiFetch(`/api/cart/items/${itemId}`, { method: "DELETE" })
                : await apiFetch(`/api/cart/items/${itemId}`, {
                      method: "PUT",
                      body: JSON.stringify({ quantity: nextQty })
                  });
        renderCartDrawer(cart);
    } catch (err) {
        showToast(err.message, "error");
    }
}

async function populateCheckoutAddressDropdown() {
    if (!state.token) return;
    try {
        const addresses = await apiFetch("/api/customers/addresses");
        state.savedAddresses = addresses;
        const select = document.getElementById("savedAddressSelect");
        select.innerHTML =
            `<option value="">-- Choose a saved address or type below --</option>` +
            addresses
                .map(
                    (a) =>
                        `<option value="${escapeHtml(a.formattedAddress)}" ${a.isDefault ? "selected" : ""}>` +
                        `${escapeHtml(a.label)}: ${escapeHtml(a.streetAddress)}, ${escapeHtml(a.city)}</option>`
                )
                .join("");

        const addrInput = document.getElementById("checkoutAddressInput");
        if (select.value) {
            addrInput.value = select.value;
        } else if (!addrInput.value && state.user?.address) {
            addrInput.value = state.user.address;
        }
    } catch (_) {
        // Fallback to manual address entry
    }
}

async function handleCheckoutSubmit(event) {
    event.preventDefault();
    const shippingAddress = document.getElementById("checkoutAddressInput").value.trim();
    const paymentMethod = document.getElementById("checkoutPaymentSelect").value;
    const notes = document.getElementById("checkoutNotesInput").value.trim();
    if (!shippingAddress) return;

    const submitBtn = document.getElementById("confirmCheckoutBtn");
    submitBtn.disabled = true;
    submitBtn.textContent = "Processing Order...";

    try {
        const headers = {};
        if (state.checkoutIdempotencyKey) {
            headers["Idempotency-Key"] = state.checkoutIdempotencyKey;
        }

        const order = await apiFetch("/api/orders/checkout", {
            method: "POST",
            headers,
            body: JSON.stringify({ shippingAddress, paymentMethod, notes })
        });

        // Reset idempotency key only after successful order persistence
        state.checkoutIdempotencyKey = null;
        document.getElementById("checkoutNotesInput").value = "";
        closeCartDrawer();
        updateCartBadge(0);
        showToast(`Order ${order.orderNumber} confirmed!`, "success");
        await loadProducts();
        switchMainView("account");
    } catch (err) {
        showToast(err.message, "error");
    } finally {
        submitBtn.disabled = false;
        submitBtn.textContent = "Confirm & Place Order";
    }
}

// =========================================================
// CUSTOMER ORDERS, TRACKING STEPPER & CANCELLATION
// =========================================================
async function loadCustomerOrders() {
    const container = document.getElementById("customerOrdersContainer");
    container.innerHTML = "<p class='muted-text'>Loading your orders...</p>";
    try {
        const orders = await apiFetch("/api/orders");
        if (!orders.length) {
            container.innerHTML = `
                <div class="empty-state">
                    <h3>No orders placed yet</h3>
                    <p>Browse our catalog and place your first order to track delivery here.</p>
                </div>`;
            return;
        }
        container.innerHTML = orders.map((o) => buildCustomerOrderCard(o)).join("");
    } catch (err) {
        container.innerHTML = `<div class="empty-state">${escapeHtml(err.message)}</div>`;
    }
}

function buildOrderStepper(status) {
    if (status === "CANCELLED") {
        return `<div class="order-stepper"><div class="step-node cancelled" style="grid-column: 1 / -1;">ORDER CANCELLED &amp; STOCK RESTORED</div></div>`;
    }
    const stages = ["PLACED", "CONFIRMED", "SHIPPED", "DELIVERED"];
    const activeIdx = stages.indexOf(status);
    return `
        <div class="order-stepper">
            ${stages
                .map((stage, idx) => `<div class="step-node ${idx <= activeIdx ? "done" : ""}">${stage}</div>`)
                .join("")}
        </div>`;
}

function buildCustomerOrderCard(order) {
    const placedAt = new Date(order.createdAt).toLocaleString("en-IN");
    const canCancel = order.status === "PLACED" || order.status === "CONFIRMED";
    const linesHtml = order.items
        .map(
            (i) => `
            <tr>
                <td>${escapeHtml(i.productName)}</td>
                <td>${formatINR(i.unitPrice)} &times; ${i.quantity}</td>
                <td style="text-align:right;"><strong>${formatINR(i.subtotal)}</strong></td>
            </tr>`
        )
        .join("");

    return `
        <div class="order-card">
            <div class="order-top">
                <div>
                    <strong>${escapeHtml(order.orderNumber)}</strong> &middot; <span class="muted-text">${placedAt}</span>
                    <div class="muted-text">Payment: ${escapeHtml(order.paymentMethod)} (${escapeHtml(order.paymentStatus)})</div>
                </div>
                <span class="status-pill ${escapeHtml(order.status)}">${escapeHtml(order.status)}</span>
            </div>
            ${buildOrderStepper(order.status)}
            <table class="order-lines"><tbody>${linesHtml}</tbody></table>
            <div class="order-bottom">
                <div>
                    <small class="muted-text">Deliver to: ${escapeHtml(order.shippingAddress)}</small>
                    ${order.notes ? `<div><small class="muted-text">Note: ${escapeHtml(order.notes)}</small></div>` : ""}
                </div>
                <div style="display:flex; align-items:center; gap:0.75rem;">
                    <strong>Total: ${formatINR(order.totalAmount)}</strong>
                    ${
                        canCancel
                            ? `<button type="button" class="btn btn-sm btn-danger" data-cancel-order="${order.orderId}" data-order-num="${escapeHtml(order.orderNumber)}">Cancel Order</button>`
                            : ""
                    }
                </div>
            </div>
        </div>`;
}

// =========================================================
// CUSTOMER ADDRESSES & PROFILE
// =========================================================
async function loadCustomerAddresses() {
    const container = document.getElementById("customerAddressesList");
    container.innerHTML = "<p class='muted-text'>Loading addresses...</p>";
    try {
        const addresses = await apiFetch("/api/customers/addresses");
        state.savedAddresses = addresses;
        if (!addresses.length) {
            container.innerHTML = `<div class="empty-state">No saved addresses yet. Add one on the left for faster checkout.</div>`;
            return;
        }
        container.innerHTML = addresses
            .map(
                (a) => `
                <div class="panel-card">
                    <div class="order-top" style="margin-bottom:0.4rem; padding-bottom:0.4rem;">
                        <div>
                            <strong>${escapeHtml(a.label)}</strong> &mdash; ${escapeHtml(a.recipientName)} (${escapeHtml(a.phone)})
                        </div>
                        ${a.isDefault ? `<span class="status-pill ACTIVE">DEFAULT</span>` : ""}
                    </div>
                    <p class="muted-text">${escapeHtml(a.streetAddress)}, ${escapeHtml(a.city)}, ${escapeHtml(a.state)} - ${escapeHtml(a.postalCode)}</p>
                    <div style="margin-top:0.65rem;">
                        <button type="button" class="btn btn-sm btn-danger" data-delete-address="${a.id}">Delete</button>
                    </div>
                </div>`
            )
            .join("");
    } catch (err) {
        container.innerHTML = `<div class="empty-state">${escapeHtml(err.message)}</div>`;
    }
}

function populateProfileForm() {
    if (!state.user) return;
    document.getElementById("profFullName").value = state.user.fullName || "";
    document.getElementById("profEmail").value = state.user.email || "";
    document.getElementById("profPhone").value = state.user.phone || "";
    document.getElementById("profAddress").value = state.user.address || "";
}

// =========================================================
// AUTH MODAL
// =========================================================
function openAuthModal(tab = "login") {
    document.getElementById("authModal").classList.remove("hidden");
    switchAuthModalTab(tab);
}

function closeAuthModal() {
    document.getElementById("authModal").classList.add("hidden");
}

function switchAuthModalTab(tab) {
    const isLogin = tab === "login";
    document.getElementById("authModalHeading").textContent = isLogin ? "Sign In to QuickCart" : "Create QuickCart Account";
    document.getElementById("authTabLogin").classList.toggle("active", isLogin);
    document.getElementById("authTabRegister").classList.toggle("active", !isLogin);
    document.getElementById("loginSubmitForm").classList.toggle("hidden", !isLogin);
    document.getElementById("registerSubmitForm").classList.toggle("hidden", isLogin);
}

// Expose shared utilities to js/admin.js
window.QC = {
    state,
    apiFetch,
    escapeHtml,
    formatINR,
    showToast,
    openConfirmDialog,
    switchMainView,
    loadCategories,
    loadProducts
};

// =========================================================
// DOM INITIALIZATION & EVENT WIRING
// =========================================================
document.addEventListener("DOMContentLoaded", async () => {
    syncAuthNavigation();
    await loadCategories();
    if (state.token) {
        await Promise.all([syncWishlistIds(), loadCart()]);
    }
    await loadProducts();

    // Navbar & Main View Switching
    document.getElementById("navHomeBtn").addEventListener("click", (e) => {
        e.preventDefault();
        switchMainView("storefront");
    });
    document.getElementById("navShopBtn").addEventListener("click", () => switchMainView("storefront"));
    document.getElementById("accountBackToShopBtn").addEventListener("click", () => switchMainView("storefront"));
    document.getElementById("adminBackToShopBtn").addEventListener("click", () => switchMainView("storefront"));
    document.getElementById("navAccountBtn").addEventListener("click", () => switchMainView("account"));
    document.getElementById("navAdminBtn").addEventListener("click", () => switchMainView("admin"));
    document.getElementById("navWishlistBtn").addEventListener("click", () => {
        switchMainView("account");
        openAccountTab("wishlist");
    });
    document.getElementById("heroTrackOrderBtn").addEventListener("click", () => {
        if (!state.token) {
            openAuthModal("login");
            return;
        }
        switchMainView("account");
        openAccountTab("orders");
    });
    document.getElementById("logoutBtn").addEventListener("click", () => {
        clearSession();
        loadProducts();
        showToast("Signed out safely.");
    });

    // Search & Filters
    document.getElementById("globalSearchBtn").addEventListener("click", () => {
        state.keyword = document.getElementById("globalSearchInput").value.trim();
        state.page = 0;
        switchMainView("storefront");
        loadProducts();
    });
    document.getElementById("globalSearchInput").addEventListener("keydown", (e) => {
        if (e.key === "Enter") document.getElementById("globalSearchBtn").click();
    });

    document.getElementById("categoryPillBar").addEventListener("click", (e) => {
        const pill = e.target.closest("[data-pill-cat]");
        if (!pill) return;
        state.categoryId = pill.dataset.pillCat;
        document.getElementById("categoryFilterSelect").value = state.categoryId;
        state.page = 0;
        loadCategories();
        loadProducts();
    });

    document.getElementById("applyFiltersBtn").addEventListener("click", () => {
        state.categoryId = document.getElementById("categoryFilterSelect").value;
        state.minPrice = document.getElementById("minPriceInput").value;
        state.maxPrice = document.getElementById("maxPriceInput").value;
        state.inStockOnly = document.getElementById("inStockOnlyCheckbox").checked;
        state.page = 0;
        loadCategories();
        loadProducts();
    });

    document.getElementById("resetFiltersBtn").addEventListener("click", () => {
        state.categoryId = "";
        state.keyword = "";
        state.minPrice = "";
        state.maxPrice = "";
        state.inStockOnly = false;
        state.sortBy = "createdAt";
        state.sortDir = "desc";
        state.page = 0;
        document.getElementById("globalSearchInput").value = "";
        document.getElementById("categoryFilterSelect").value = "";
        document.getElementById("minPriceInput").value = "";
        document.getElementById("maxPriceInput").value = "";
        document.getElementById("inStockOnlyCheckbox").checked = false;
        document.getElementById("sortOrderSelect").value = "createdAt,desc";
        loadCategories();
        loadProducts();
    });

    document.getElementById("sortOrderSelect").addEventListener("change", (e) => {
        const [sortBy, sortDir] = e.target.value.split(",");
        state.sortBy = sortBy;
        state.sortDir = sortDir;
        state.page = 0;
        loadProducts();
    });

    // Product Grid Event Delegation
    document.getElementById("catalogProductGrid").addEventListener("click", (e) => {
        const wishBtn = e.target.closest("[data-toggle-wishlist]");
        if (wishBtn) {
            e.stopPropagation();
            toggleWishlist(wishBtn.dataset.toggleWishlist);
            return;
        }
        const addBtn = e.target.closest("[data-add-cart]");
        if (addBtn) {
            addToCart(addBtn.dataset.addCart);
            return;
        }
        const detailTrigger = e.target.closest("[data-view-product]");
        if (detailTrigger) {
            openProductDetailModal(detailTrigger.dataset.viewProduct);
        }
    });

    // Account Tabs & Delegated Actions
    document.querySelectorAll("[data-account-tab]").forEach((btn) => {
        btn.addEventListener("click", () => openAccountTab(btn.dataset.accountTab));
    });

    document.getElementById("customerWishlistGrid").addEventListener("click", async (e) => {
        const moveBtn = e.target.closest("[data-move-wishlist]");
        if (moveBtn) {
            try {
                const cart = await apiFetch(`/api/wishlist/${moveBtn.dataset.moveWishlist}/move-to-cart`, {
                    method: "POST"
                });
                updateCartBadge(cart.totalItems);
                showToast("Moved to shopping cart!", "success");
                await loadCustomerWishlist();
                await loadProducts();
            } catch (err) {
                showToast(err.message, "error");
            }
            return;
        }
        const remBtn = e.target.closest("[data-remove-wishlist]");
        if (remBtn) {
            await toggleWishlist(remBtn.dataset.removeWishlist);
            await loadCustomerWishlist();
        }
    });

    document.getElementById("customerOrdersContainer").addEventListener("click", (e) => {
        const cancelBtn = e.target.closest("[data-cancel-order]");
        if (!cancelBtn) return;
        const orderId = cancelBtn.dataset.cancelOrder;
        const orderNum = cancelBtn.dataset.orderNum;
        openConfirmDialog({
            title: `Cancel Order ${orderNum}?`,
            message: "Cancelling this order will immediately restore the items to store inventory and void/refund your simulated payment.",
            confirmLabel: "Yes, Cancel Order",
            onConfirm: async () => {
                try {
                    await apiFetch(`/api/orders/${orderId}/cancel`, {
                        method: "POST",
                        body: JSON.stringify({ reason: "Cancelled by customer via My Account" })
                    });
                    showToast(`Order ${orderNum} cancelled & stock restored.`, "success");
                    await loadCustomerOrders();
                    await loadProducts();
                } catch (err) {
                    showToast(err.message, "error");
                }
            }
        });
    });

    document.getElementById("addAddressForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            await apiFetch("/api/customers/addresses", {
                method: "POST",
                body: JSON.stringify({
                    label: document.getElementById("addrLabel").value,
                    recipientName: document.getElementById("addrRecipient").value,
                    phone: document.getElementById("addrPhone").value,
                    postalCode: document.getElementById("addrPostal").value,
                    streetAddress: document.getElementById("addrStreet").value,
                    city: document.getElementById("addrCity").value,
                    state: document.getElementById("addrState").value,
                    isDefault: document.getElementById("addrIsDefault").checked
                })
            });
            e.target.reset();
            document.getElementById("addrLabel").value = "Home";
            showToast("Delivery address saved!", "success");
            await loadCustomerAddresses();
        } catch (err) {
            showToast(err.message, "error");
        }
    });

    document.getElementById("customerAddressesList").addEventListener("click", async (e) => {
        const delBtn = e.target.closest("[data-delete-address]");
        if (!delBtn) return;
        try {
            await apiFetch(`/api/customers/addresses/${delBtn.dataset.deleteAddress}`, { method: "DELETE" });
            showToast("Address removed.");
            await loadCustomerAddresses();
        } catch (err) {
            showToast(err.message, "error");
        }
    });

    document.getElementById("updateProfileForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            const updatedUser = await apiFetch("/api/customers/profile", {
                method: "PUT",
                body: JSON.stringify({
                    fullName: document.getElementById("profFullName").value,
                    phone: document.getElementById("profPhone").value,
                    address: document.getElementById("profAddress").value
                })
            });
            state.user = updatedUser;
            localStorage.setItem("qc_user", JSON.stringify(updatedUser));
            syncAuthNavigation();
            showToast("Profile updated!", "success");
        } catch (err) {
            showToast(err.message, "error");
        }
    });

    document.getElementById("changePasswordForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            await apiFetch("/api/customers/password", {
                method: "PUT",
                body: JSON.stringify({
                    currentPassword: document.getElementById("currPassword").value,
                    newPassword: document.getElementById("newPassword").value
                })
            });
            e.target.reset();
            showToast("Password changed successfully!", "success");
        } catch (err) {
            showToast(err.message, "error");
        }
    });

    // Cart Drawer & Checkout
    document.getElementById("openCartDrawerBtn").addEventListener("click", openCartDrawer);
    document.getElementById("closeCartDrawerBtn").addEventListener("click", closeCartDrawer);
    document.getElementById("drawerBackdrop").addEventListener("click", closeCartDrawer);
    document.getElementById("savedAddressSelect").addEventListener("change", (e) => {
        if (e.target.value) {
            document.getElementById("checkoutAddressInput").value = e.target.value;
        }
    });
    document.getElementById("cartDrawerItems").addEventListener("click", (e) => {
        const qtyBtn = e.target.closest("[data-cart-qty]");
        if (qtyBtn) {
            updateCartItemQuantity(qtyBtn.dataset.cartQty, Number(qtyBtn.dataset.nextQty));
            return;
        }
        const remBtn = e.target.closest("[data-cart-remove]");
        if (remBtn) {
            updateCartItemQuantity(remBtn.dataset.cartRemove, 0);
        }
    });
    document.getElementById("checkoutSubmitForm").addEventListener("submit", handleCheckoutSubmit);

    // Modals
    document.getElementById("openLoginModalBtn").addEventListener("click", () => openAuthModal("login"));
    document.getElementById("openRegisterModalBtn").addEventListener("click", () => openAuthModal("register"));
    document.getElementById("closeAuthModalBtn").addEventListener("click", closeAuthModal);
    document.getElementById("authTabLogin").addEventListener("click", () => switchAuthModalTab("login"));
    document.getElementById("authTabRegister").addEventListener("click", () => switchAuthModalTab("register"));
    document.getElementById("closeDetailModalBtn").addEventListener("click", () => {
        document.getElementById("productDetailModal").classList.add("hidden");
    });

    document.getElementById("closeConfirmModalBtn").addEventListener("click", closeConfirmDialog);
    document.getElementById("confirmCancelBtn").addEventListener("click", closeConfirmDialog);
    document.getElementById("confirmProceedBtn").addEventListener("click", async () => {
        const action = pendingConfirmAction;
        closeConfirmDialog();
        if (typeof action === "function") await action();
    });

    document.getElementById("loginSubmitForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            const auth = await apiFetch("/api/auth/login", {
                method: "POST",
                body: JSON.stringify({
                    email: document.getElementById("loginEmailInput").value,
                    password: document.getElementById("loginPasswordInput").value
                })
            });
            saveSession(auth);
            closeAuthModal();
            showToast(`Welcome back, ${auth.user.fullName}!`, "success");
            await Promise.all([syncWishlistIds(), loadCart()]);
            await loadProducts();
        } catch (err) {
            showToast(err.message, "error");
        }
    });

    document.getElementById("registerSubmitForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        try {
            const auth = await apiFetch("/api/auth/register", {
                method: "POST",
                body: JSON.stringify({
                    fullName: document.getElementById("regNameInput").value,
                    email: document.getElementById("regEmailInput").value,
                    password: document.getElementById("regPasswordInput").value,
                    phone: document.getElementById("regPhoneInput").value,
                    address: document.getElementById("regAddressInput").value
                })
            });
            saveSession(auth);
            closeAuthModal();
            showToast("Account created! Welcome to QuickCart.", "success");
            await Promise.all([syncWishlistIds(), loadCart()]);
            await loadProducts();
        } catch (err) {
            showToast(err.message, "error");
        }
    });
});