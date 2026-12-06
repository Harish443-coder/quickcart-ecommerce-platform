(function () {
    const adminCache = {
        products: [],
        orders: []
    };

    function qc() {
        return window.QC;
    }

    // =========================================================
    // CONSOLE ENTRY & TAB SWITCHING
    // =========================================================
    window.initAdminConsole = function () {
        if (!qc().state.token || qc().state.user?.role !== "ADMIN") {
            qc().showToast("Administrator access required.", "error");
            qc().switchMainView("storefront");
            return;
        }
        openAdminTab("dashboard");
    };

    function openAdminTab(tabName) {
        document.querySelectorAll("[data-admin-tab]").forEach((btn) => {
            btn.classList.toggle("active", btn.dataset.adminTab === tabName);
        });
        document.querySelectorAll(".admin-panel").forEach((panel) => {
            panel.classList.toggle("hidden", panel.id !== `adminTab-${tabName}`);
        });

        if (tabName === "dashboard") loadAdminDashboard();
        if (tabName === "products") loadAdminProductsTab();
        if (tabName === "inventory") loadAdminInventoryTab();
        if (tabName === "orders") loadAdminOrdersTab();
        if (tabName === "customers") loadAdminCustomersTab();
        if (tabName === "reports") loadAdminReportsTab();
    }

    // =========================================================
    // TAB 1: DASHBOARD & KPIS
    // =========================================================
    async function loadAdminDashboard() {
        const kpiGrid = document.getElementById("adminKpiGrid");
        kpiGrid.innerHTML = "<p class='muted-text'>Loading real-time store telemetry...</p>";

        try {
            const data = await qc().apiFetch("/api/admin/reports/dashboard");

            kpiGrid.innerHTML = `
                <div class="kpi-card">
                    <div class="kpi-label">Net Store Sales</div>
                    <div class="kpi-value">${qc().formatINR(data.totalSales)}</div>
                    <div class="kpi-sub">Avg Order: ${qc().formatINR(data.averageOrderValue)}</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-label">Total Orders</div>
                    <div class="kpi-value">${data.totalOrders}</div>
                    <div class="kpi-sub">${data.activeOrders} active &middot; ${data.cancelledOrders} cancelled</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-label">Registered Customers</div>
                    <div class="kpi-value">${data.totalCustomers}</div>
                    <div class="kpi-sub">Active shopper accounts</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-label">Active Catalog SKUs</div>
                    <div class="kpi-value">${data.totalActiveProducts}</div>
                    <div class="kpi-sub">${data.lowStockCount} low stock &middot; ${data.outOfStockCount} out</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-label">Inventory Retail Value</div>
                    <div class="kpi-value">${qc().formatINR(data.totalInventoryValue)}</div>
                    <div class="kpi-sub">On-hand active stock</div>
                </div>
            `;

            renderRevenueBarChart("dashDailyChart", data.dailySalesTrend || []);
            renderStatusBreakdown(data.ordersByStatus || {});
            renderDashLowStock(data.lowStockProducts || []);
            renderDashTopProducts(data.topSellingProducts || []);
            renderDashRecentOrders(data.recentOrders || []);
        } catch (err) {
            kpiGrid.innerHTML = `<div class="empty-state">${qc().escapeHtml(err.message)}</div>`;
        }
    }

    function renderRevenueBarChart(containerId, points) {
        const container = document.getElementById(containerId);
        if (!points.length) {
            container.innerHTML = `<div class="empty-state" style="width:100%;">No sales data in selected period.</div>`;
            return;
        }

        const maxRev = Math.max(...points.map((p) => Number(p.revenue || 0)), 1);
        container.innerHTML = points
            .map((pt) => {
                const rev = Number(pt.revenue || 0);
                const heightPct = Math.max(4, Math.round((rev / maxRev) * 100));
                const shortDate = pt.date.slice(5); // MM-DD
                const compactAmt = rev >= 1000 ? `₹${(rev / 1000).toFixed(1)}k` : `₹${Math.round(rev)}`;
                return `
                    <div class="bar-col" title="${pt.date}: ${qc().formatINR(rev)} (${pt.orderCount} orders)">
                        <span class="bar-amount">${rev > 0 ? compactAmt : ""}</span>
                        <div class="bar-fill" style="height:${heightPct}%;"></div>
                        <span class="bar-date">${shortDate}</span>
                    </div>`;
            })
            .join("");
    }

    function renderStatusBreakdown(statusMap) {
        const container = document.getElementById("dashStatusBreakdown");
        const entries = Object.entries(statusMap);
        if (!entries.length) {
            container.innerHTML = `<p class="muted-text">No order records yet.</p>`;
            return;
        }
        container.innerHTML = entries
            .map(
                ([status, count]) => `
                <div class="breakdown-row">
                    <span class="status-pill ${qc().escapeHtml(status)}">${qc().escapeHtml(status)}</span>
                    <strong>${count} orders</strong>
                </div>`
            )
            .join("");
    }

    function renderDashLowStock(items) {
        const container = document.getElementById("dashLowStockList");
        if (!items.length) {
            container.innerHTML = `<div class="empty-state">All active products are above their low-stock thresholds.</div>`;
            return;
        }
        container.innerHTML = `
            <table class="data-table">
                <thead>
                    <tr>
                        <th>Product</th>
                        <th>Stock</th>
                        <th>Alert At</th>
                        <th>Action</th>
                    </tr>
                </thead>
                <tbody>
                    ${items
                        .map(
                            (p) => `
                        <tr>
                            <td><strong>${qc().escapeHtml(p.name)}</strong></td>
                            <td><span class="stock-badge ${p.stockQuantity === 0 ? "out" : "low"}">${p.stockQuantity}</span></td>
                            <td>${p.lowStockThreshold}</td>
                            <td>
                                <button type="button" class="btn btn-sm btn-primary"
                                        data-open-stock="replenish"
                                        data-prod-id="${p.id}"
                                        data-prod-name="${qc().escapeHtml(p.name)}"
                                        data-prod-stock="${p.stockQuantity}">
                                    Restock
                                </button>
                            </td>
                        </tr>`
                        )
                        .join("")}
                </tbody>
            </table>`;
    }

    function renderDashTopProducts(items) {
        const container = document.getElementById("dashTopProductsList");
        if (!items.length) {
            container.innerHTML = `<div class="empty-state">No completed product sales recorded yet.</div>`;
            return;
        }
        container.innerHTML = `
            <table class="data-table">
                <thead>
                    <tr>
                        <th>Product</th>
                        <th>Sold</th>
                        <th>Revenue</th>
                    </tr>
                </thead>
                <tbody>
                    ${items
                        .map(
                            (item) => `
                        <tr>
                            <td><strong>${qc().escapeHtml(item.productName)}</strong></td>
                            <td>${item.unitsSold} units</td>
                            <td><strong>${qc().formatINR(item.totalRevenue)}</strong></td>
                        </tr>`
                        )
                        .join("")}
                </tbody>
            </table>`;
    }

    function renderDashRecentOrders(orders) {
        const container = document.getElementById("dashRecentOrdersList");
        if (!orders.length) {
            container.innerHTML = `<div class="empty-state">No customer orders placed yet.</div>`;
            return;
        }
        container.innerHTML = orders.map((o) => buildAdminOrderCard(o)).join("");
    }

    // =========================================================
    // TAB 2: PRODUCTS & CATEGORIES MANAGEMENT
    // =========================================================
    async function loadAdminProductsTab() {
        await populateAdminCategorySelects();
        const tbody = document.getElementById("adminProductsTbody");
        tbody.innerHTML = `<tr><td colspan="7" class="muted-text">Loading catalog records...</td></tr>`;

        try {
            const products = await qc().apiFetch("/api/products/admin/all");
            adminCache.products = products;

            if (!products.length) {
                tbody.innerHTML = `<tr><td colspan="7" class="muted-text">No products found.</td></tr>`;
                return;
            }

            tbody.innerHTML = products
                .map((p) => {
                    const stockBadgeClass = !p.inStock ? "out" : p.lowStock ? "low" : "";
                    return `
                        <tr>
                            <td>#${p.id}</td>
                            <td>
                                <strong>${qc().escapeHtml(p.name)}</strong>
                                <div class="muted-text">${qc().escapeHtml((p.description || "").slice(0, 60))}</div>
                            </td>
                            <td>${qc().escapeHtml(p.categoryName)}</td>
                            <td><strong>${qc().formatINR(p.price)}</strong></td>
                            <td>
                                <span class="stock-badge ${stockBadgeClass}">${p.stockQuantity}</span>
                                <small class="muted-text">(alert &le; ${p.lowStockThreshold})</small>
                            </td>
                            <td>
                                <span class="status-pill ${p.active ? "ACTIVE" : "INACTIVE"}">
                                    ${p.active ? "ACTIVE" : "INACTIVE"}
                                </span>
                            </td>
                            <td>
                                <div style="display:flex; gap:0.35rem; flex-wrap:wrap;">
                                    <button type="button" class="btn btn-sm btn-outline" data-edit-prod="${p.id}">Edit</button>
                                    <button type="button" class="btn btn-sm btn-primary"
                                            data-open-stock="replenish"
                                            data-prod-id="${p.id}"
                                            data-prod-name="${qc().escapeHtml(p.name)}"
                                            data-prod-stock="${p.stockQuantity}">
                                        +Stock
                                    </button>
                                    ${
                                        p.active
                                            ? `<button type="button" class="btn btn-sm btn-danger" data-deactivate-prod="${p.id}" data-prod-name="${qc().escapeHtml(p.name)}">Deactivate</button>`
                                            : ""
                                    }
                                </div>
                            </td>
                        </tr>`;
                })
                .join("");
        } catch (err) {
            tbody.innerHTML = `<tr><td colspan="7">${qc().escapeHtml(err.message)}</td></tr>`;
        }
    }

    async function populateAdminCategorySelects() {
        const categories = await qc().apiFetch("/api/categories");
        qc().state.categories = categories;
        const optionsHtml =
            `<option value="">Select Category</option>` +
            categories.map((c) => `<option value="${c.id}">${qc().escapeHtml(c.name)}</option>`).join("");

        document.getElementById("newProdCategory").innerHTML = optionsHtml;
        document.getElementById("editProdCategory").innerHTML = optionsHtml;
    }

    function openEditProductModal(productId) {
        const product = adminCache.products.find((p) => String(p.id) === String(productId));
        if (!product) return;

        document.getElementById("editProdId").value = product.id;
        document.getElementById("editProdCategory").value = product.categoryId;
        document.getElementById("editProdName").value = product.name;
        document.getElementById("editProdPrice").value = product.price;
        document.getElementById("editProdThreshold").value = product.lowStockThreshold;
        document.getElementById("editProdImage").value = product.imageUrl || "";
        document.getElementById("editProdDesc").value = product.description || "";
        document.getElementById("editProdActive").checked = Boolean(product.active);

        document.getElementById("editProductModal").classList.remove("hidden");
    }

    // =========================================================
    // TAB 3: INVENTORY MANAGEMENT & AUDIT LEDGER
    // =========================================================
    async function loadAdminInventoryTab() {
        await Promise.all([loadInventoryStockTable(), loadInventoryMovementsTable()]);
    }

    async function loadInventoryStockTable() {
        const tbody = document.getElementById("adminInventoryTbody");
        tbody.innerHTML = `<tr><td colspan="6" class="muted-text">Loading stock levels...</td></tr>`;
        try {
            const products = await qc().apiFetch("/api/products/admin/all");
            adminCache.products = products;
            tbody.innerHTML = products
                .map((p) => {
                    let healthLabel = "Healthy";
                    let badgeClass = "";
                    if (!p.inStock) {
                        healthLabel = "Out of Stock";
                        badgeClass = "out";
                    } else if (p.lowStock) {
                        healthLabel = "Low Stock Alert";
                        badgeClass = "low";
                    }
                    return `
                        <tr>
                            <td><strong>${qc().escapeHtml(p.name)}</strong></td>
                            <td>${qc().escapeHtml(p.categoryName)}</td>
                            <td><strong>${p.stockQuantity}</strong> units</td>
                            <td>${p.lowStockThreshold} units</td>
                            <td><span class="stock-badge ${badgeClass}">${healthLabel}</span></td>
                            <td>
                                <div style="display:flex; gap:0.4rem;">
                                    <button type="button" class="btn btn-sm btn-primary"
                                            data-open-stock="replenish"
                                            data-prod-id="${p.id}"
                                            data-prod-name="${qc().escapeHtml(p.name)}"
                                            data-prod-stock="${p.stockQuantity}">
                                        Replenish (+)
                                    </button>
                                    <button type="button" class="btn btn-sm btn-outline"
                                            data-open-stock="adjust"
                                            data-prod-id="${p.id}"
                                            data-prod-name="${qc().escapeHtml(p.name)}"
                                            data-prod-stock="${p.stockQuantity}">
                                        Cycle Adjust
                                    </button>
                                </div>
                            </td>
                        </tr>`;
                })
                .join("");
        } catch (err) {
            tbody.innerHTML = `<tr><td colspan="6">${qc().escapeHtml(err.message)}</td></tr>`;
        }
    }

    async function loadInventoryMovementsTable() {
        const tbody = document.getElementById("adminMovementsTbody");
        tbody.innerHTML = `<tr><td colspan="7" class="muted-text">Loading audit ledger...</td></tr>`;
        try {
            const page = await qc().apiFetch("/api/admin/inventory/movements?page=0&size=25");
            const rows = page.content || [];
            if (!rows.length) {
                tbody.innerHTML = `<tr><td colspan="7" class="muted-text">No inventory movements recorded yet.</td></tr>`;
                return;
            }
            tbody.innerHTML = rows
                .map((m) => {
                    const ts = new Date(m.createdAt).toLocaleString("en-IN");
                    const signedDelta = m.quantityChange > 0 ? `+${m.quantityChange}` : `${m.quantityChange}`;
                    return `
                        <tr>
                            <td>${ts}</td>
                            <td><strong>${qc().escapeHtml(m.productName)}</strong></td>
                            <td><span class="movement-pill ${qc().escapeHtml(m.movementType)}">${qc().escapeHtml(m.movementType)}</span></td>
                            <td><strong>${signedDelta}</strong></td>
                            <td>${m.stockBefore} &rarr; ${m.stockAfter}</td>
                            <td>${m.orderNumber ? qc().escapeHtml(m.orderNumber) : "&mdash;"}</td>
                            <td>${qc().escapeHtml(m.reason || "")}</td>
                        </tr>`;
                })
                .join("");
        } catch (err) {
            tbody.innerHTML = `<tr><td colspan="7">${qc().escapeHtml(err.message)}</td></tr>`;
        }
    }

    function openStockModal(mode, productId, productName, currentStock) {
        document.getElementById("stockProdId").value = productId;
        document.getElementById("stockActionMode").value = mode;
        document.getElementById("stockQtyInput").value = "";
        document.getElementById("stockReasonInput").value = "";

        if (mode === "replenish") {
            document.getElementById("stockModalTitle").textContent = `Replenish Stock: ${productName}`;
            document.getElementById("stockModalSubtitle").textContent =
                `Current on-hand stock: ${currentStock} units. Enter incoming shipment quantity to add.`;
            document.getElementById("stockQtyLabel").firstChild.textContent = "Units Received to Add ";
            document.getElementById("stockQtyInput").min = "1";
        } else {
            document.getElementById("stockModalTitle").textContent = `Manual Cycle Adjustment: ${productName}`;
            document.getElementById("stockModalSubtitle").textContent =
                `Current system stock: ${currentStock} units. Set exact verified physical count.`;
            document.getElementById("stockQtyLabel").firstChild.textContent = "Verified Physical Stock Count ";
            document.getElementById("stockQtyInput").min = "0";
            document.getElementById("stockQtyInput").value = currentStock;
        }

        document.getElementById("stockModal").classList.remove("hidden");
    }

    // =========================================================
    // TAB 4: ORDER FULFILLMENT
    // =========================================================
    async function loadAdminOrdersTab() {
        const container = document.getElementById("adminAllOrdersList");
        container.innerHTML = "<p class='muted-text'>Loading customer orders...</p>";
        try {
            const orders = await qc().apiFetch("/api/orders/admin/all");
            adminCache.orders = orders;
            renderFilteredAdminOrders();
        } catch (err) {
            container.innerHTML = `<div class="empty-state">${qc().escapeHtml(err.message)}</div>`;
        }
    }

    function renderFilteredAdminOrders() {
        const container = document.getElementById("adminAllOrdersList");
        const filterStatus = document.getElementById("adminOrderStatusFilter").value;
        const filtered = filterStatus
            ? adminCache.orders.filter((o) => o.status === filterStatus)
            : adminCache.orders;

        if (!filtered.length) {
            container.innerHTML = `<div class="empty-state">No orders match the selected status filter.</div>`;
            return;
        }
        container.innerHTML = filtered.map((o) => buildAdminOrderCard(o)).join("");
    }

    function buildAdminOrderCard(order) {
        const placedAt = new Date(order.createdAt).toLocaleString("en-IN");
        const locked = order.status === "DELIVERED" || order.status === "CANCELLED";
        const itemsHtml = order.items
            .map(
                (i) => `
                <tr>
                    <td>${qc().escapeHtml(i.productName)}</td>
                    <td>${qc().formatINR(i.unitPrice)} &times; ${i.quantity}</td>
                    <td style="text-align:right;"><strong>${qc().formatINR(i.subtotal)}</strong></td>
                </tr>`
            )
            .join("");

        const actionControls = locked
            ? `<span class="muted-text">Final state (${qc().escapeHtml(order.status)})</span>`
            : `<div style="display:flex; gap:0.45rem; align-items:center;">
                   <select data-admin-status-select="${order.orderId}" style="width:auto;">
                       ${["PLACED", "CONFIRMED", "SHIPPED", "DELIVERED", "CANCELLED"]
                           .map((st) => `<option value="${st}" ${order.status === st ? "selected" : ""}>${st}</option>`)
                           .join("")}
                   </select>
                   <button type="button" class="btn btn-sm btn-primary" data-admin-update-order="${order.orderId}" data-order-num="${qc().escapeHtml(order.orderNumber)}">
                       Update Status
                   </button>
               </div>`;

        return `
            <div class="order-card">
                <div class="order-top">
                    <div>
                        <strong>${qc().escapeHtml(order.orderNumber)}</strong> &middot; <span class="muted-text">${placedAt}</span>
                        <div><strong>${qc().escapeHtml(order.customerName)}</strong> (${qc().escapeHtml(order.customerEmail)})</div>
                        <div class="muted-text">Payment: ${qc().escapeHtml(order.paymentMethod)} &middot; ${qc().escapeHtml(order.paymentStatus)}</div>
                    </div>
                    <span class="status-pill ${qc().escapeHtml(order.status)}">${qc().escapeHtml(order.status)}</span>
                </div>
                <table class="order-lines"><tbody>${itemsHtml}</tbody></table>
                <div class="order-bottom">
                    <div>
                        <small class="muted-text">Ship to: ${qc().escapeHtml(order.shippingAddress)}</small>
                        ${order.notes ? `<div><small class="muted-text">Note: ${qc().escapeHtml(order.notes)}</small></div>` : ""}
                    </div>
                    <div style="display:flex; align-items:center; gap:0.85rem; flex-wrap:wrap;">
                        <strong>Total: ${qc().formatINR(order.totalAmount)}</strong>
                        ${actionControls}
                    </div>
                </div>
            </div>`;
    }

    // =========================================================
    // TAB 5: CUSTOMER ACCOUNTS
    // =========================================================
    async function loadAdminCustomersTab() {
        const tbody = document.getElementById("adminCustomersTbody");
        tbody.innerHTML = `<tr><td colspan="9" class="muted-text">Loading customer accounts...</td></tr>`;
        try {
            const users = await qc().apiFetch("/api/admin/customers");
            tbody.innerHTML = users
                .map(
                    (u) => `
                    <tr>
                        <td>#${u.id}</td>
                        <td><strong>${qc().escapeHtml(u.fullName)}</strong></td>
                        <td>${qc().escapeHtml(u.email)}</td>
                        <td>${qc().escapeHtml(u.phone || "—")}</td>
                        <td><span class="status-pill">${qc().escapeHtml(u.role)}</span></td>
                        <td>${u.orderCount}</td>
                        <td><strong>${qc().formatINR(u.totalSpent)}</strong></td>
                        <td>
                            <span class="status-pill ${u.active ? "ACTIVE" : "INACTIVE"}">
                                ${u.active ? "ACTIVE" : "SUSPENDED"}
                            </span>
                        </td>
                        <td>
                            <button type="button"
                                    class="btn btn-sm ${u.active ? "btn-danger" : "btn-outline"}"
                                    data-toggle-user-id="${u.id}"
                                    data-toggle-user-next="${!u.active}"
                                    data-toggle-user-name="${qc().escapeHtml(u.fullName)}">
                                ${u.active ? "Suspend" : "Activate"}
                            </button>
                        </td>
                    </tr>`
                )
                .join("");
        } catch (err) {
            tbody.innerHTML = `<tr><td colspan="9">${qc().escapeHtml(err.message)}</td></tr>`;
        }
    }

    // =========================================================
    // TAB 6: SALES & INVENTORY VALUATION REPORTS
    // =========================================================
    async function loadAdminReportsTab() {
        const days = document.getElementById("reportDaysSelect").value || 30;
        const summaryGrid = document.getElementById("reportSummaryKpis");
        summaryGrid.innerHTML = "<p class='muted-text'>Generating sales &amp; inventory report...</p>";

        try {
            const report = await qc().apiFetch(`/api/admin/reports/sales-inventory?days=${days}`);

            summaryGrid.innerHTML = `
                <div class="kpi-card">
                    <div class="kpi-label">${report.daysAnalyzed}-Day Net Revenue</div>
                    <div class="kpi-value">${qc().formatINR(report.periodRevenue)}</div>
                    <div class="kpi-sub">${report.periodOrderCount} valid orders</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-label">Average Order Value</div>
                    <div class="kpi-value">${qc().formatINR(report.averageOrderValue)}</div>
                    <div class="kpi-sub">${report.periodCancelledCount} cancelled in period</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-label">Total Stock On Hand</div>
                    <div class="kpi-value">${report.totalUnitsInStock} units</div>
                    <div class="kpi-sub">${report.lowStockProductCount} low &middot; ${report.outOfStockProductCount} out</div>
                </div>
                <div class="kpi-card">
                    <div class="kpi-label">Inventory Retail Value</div>
                    <div class="kpi-value">${qc().formatINR(report.totalInventoryRetailValue)}</div>
                    <div class="kpi-sub">Active catalog valuation</div>
                </div>
            `;

            renderRevenueBarChart("reportDailyChart", report.dailySales || []);

            const catTbody = document.getElementById("reportCategoryTbody");
            catTbody.innerHTML = (report.categoryBreakdown || [])
                .map(
                    (c) => `
                    <tr>
                        <td><strong>${qc().escapeHtml(c.categoryName)}</strong></td>
                        <td>${c.activeProducts}</td>
                        <td>${c.unitsSold}</td>
                        <td><strong>${qc().formatINR(c.revenue)}</strong></td>
                    </tr>`
                )
                .join("");

            const bestTbody = document.getElementById("reportBestSellersTbody");
            const bestList = report.bestSellingProducts || [];
            if (!bestList.length) {
                bestTbody.innerHTML = `<tr><td colspan="6" class="muted-text">No product sales recorded in this window.</td></tr>`;
            } else {
                bestTbody.innerHTML = bestList
                    .map(
                        (b, idx) => `
                        <tr>
                            <td><strong>#${idx + 1}</strong></td>
                            <td><strong>${qc().escapeHtml(b.productName)}</strong></td>
                            <td>${qc().escapeHtml(b.categoryName)}</td>
                            <td>${b.unitsSold}</td>
                            <td><strong>${qc().formatINR(b.totalRevenue)}</strong></td>
                            <td>${b.currentStock}</td>
                        </tr>`
                    )
                    .join("");
            }
        } catch (err) {
            summaryGrid.innerHTML = `<div class="empty-state">${qc().escapeHtml(err.message)}</div>`;
        }
    }

    // =========================================================
    // EVENT LISTENERS
    // =========================================================
    document.addEventListener("DOMContentLoaded", () => {
        // Sub-tab navigation
        document.querySelectorAll("[data-admin-tab]").forEach((btn) => {
            btn.addEventListener("click", () => openAdminTab(btn.dataset.adminTab));
        });

        // Create Category
        document.getElementById("createCategoryForm").addEventListener("submit", async (e) => {
            e.preventDefault();
            try {
                await qc().apiFetch("/api/categories", {
                    method: "POST",
                    body: JSON.stringify({
                        name: document.getElementById("newCatName").value,
                        description: document.getElementById("newCatDesc").value
                    })
                });
                e.target.reset();
                qc().showToast("Category created!", "success");
                await Promise.all([populateAdminCategorySelects(), qc().loadCategories()]);
            } catch (err) {
                qc().showToast(err.message, "error");
            }
        });

        // Create Product
        document.getElementById("createProductForm").addEventListener("submit", async (e) => {
            e.preventDefault();
            try {
                await qc().apiFetch("/api/products", {
                    method: "POST",
                    body: JSON.stringify({
                        categoryId: Number(document.getElementById("newProdCategory").value),
                        name: document.getElementById("newProdName").value,
                        price: Number(document.getElementById("newProdPrice").value),
                        stockQuantity: Number(document.getElementById("newProdStock").value),
                        lowStockThreshold: Number(document.getElementById("newProdThreshold").value),
                        imageUrl: document.getElementById("newProdImage").value || null,
                        description: document.getElementById("newProdDesc").value
                    })
                });
                e.target.reset();
                document.getElementById("newProdThreshold").value = "5";
                qc().showToast("Product created & initial stock logged!", "success");
                await Promise.all([loadAdminProductsTab(), qc().loadProducts(), qc().loadCategories()]);
            } catch (err) {
                qc().showToast(err.message, "error");
            }
        });

        // Edit Product Modal Submit
        document.getElementById("closeEditProductModalBtn").addEventListener("click", () => {
            document.getElementById("editProductModal").classList.add("hidden");
        });

        document.getElementById("editProductForm").addEventListener("submit", async (e) => {
            e.preventDefault();
            const id = document.getElementById("editProdId").value;
            try {
                await qc().apiFetch(`/api/products/${id}`, {
                    method: "PUT",
                    body: JSON.stringify({
                        categoryId: Number(document.getElementById("editProdCategory").value),
                        name: document.getElementById("editProdName").value,
                        price: Number(document.getElementById("editProdPrice").value),
                        lowStockThreshold: Number(document.getElementById("editProdThreshold").value),
                        imageUrl: document.getElementById("editProdImage").value || null,
                        description: document.getElementById("editProdDesc").value,
                        active: document.getElementById("editProdActive").checked
                    })
                });
                document.getElementById("editProductModal").classList.add("hidden");
                qc().showToast("Product updated!", "success");
                await Promise.all([loadAdminProductsTab(), qc().loadProducts(), qc().loadCategories()]);
            } catch (err) {
                qc().showToast(err.message, "error");
            }
        });

        // Stock Replenish / Adjust Modal
        document.getElementById("closeStockModalBtn").addEventListener("click", () => {
            document.getElementById("stockModal").classList.add("hidden");
        });

        document.getElementById("stockActionForm").addEventListener("submit", async (e) => {
            e.preventDefault();
            const prodId = document.getElementById("stockProdId").value;
            const mode = document.getElementById("stockActionMode").value;
            const qty = Number(document.getElementById("stockQtyInput").value);
            const reason = document.getElementById("stockReasonInput").value.trim();

            try {
                if (mode === "replenish") {
                    await qc().apiFetch(`/api/admin/inventory/products/${prodId}/replenish`, {
                        method: "POST",
                        body: JSON.stringify({ quantityToAdd: qty, reason })
                    });
                    qc().showToast(`Added +${qty} units & logged movement.`, "success");
                } else {
                    await qc().apiFetch(`/api/admin/inventory/products/${prodId}/adjust`, {
                        method: "POST",
                        body: JSON.stringify({ newStockQuantity: qty, reason })
                    });
                    qc().showToast(`Stock adjusted to ${qty} units & logged.`, "success");
                }
                document.getElementById("stockModal").classList.add("hidden");
                await qc().loadProducts();

                if (!document.getElementById("adminTab-dashboard").classList.contains("hidden")) {
                    await loadAdminDashboard();
                }
                if (!document.getElementById("adminTab-products").classList.contains("hidden")) {
                    await loadAdminProductsTab();
                }
                if (!document.getElementById("adminTab-inventory").classList.contains("hidden")) {
                    await loadAdminInventoryTab();
                }
            } catch (err) {
                qc().showToast(err.message, "error");
            }
        });

        // Delegated Clicks inside Admin View
        document.getElementById("adminView").addEventListener("click", async (e) => {
            const stockBtn = e.target.closest("[data-open-stock]");
            if (stockBtn) {
                openStockModal(
                    stockBtn.dataset.openStock,
                    stockBtn.dataset.prodId,
                    stockBtn.dataset.prodName,
                    stockBtn.dataset.prodStock
                );
                return;
            }

            const editBtn = e.target.closest("[data-edit-prod]");
            if (editBtn) {
                openEditProductModal(editBtn.dataset.editProd);
                return;
            }

            const deactBtn = e.target.closest("[data-deactivate-prod]");
            if (deactBtn) {
                const pid = deactBtn.dataset.deactivateProd;
                const pname = deactBtn.dataset.prodName;
                qc().openConfirmDialog({
                    title: `Deactivate "${pname}"?`,
                    message: "This hides the product from the customer catalog while preserving historical order receipts and inventory audit logs.",
                    confirmLabel: "Deactivate Product",
                    onConfirm: async () => {
                        try {
                            await qc().apiFetch(`/api/products/${pid}`, { method: "DELETE" });
                            qc().showToast("Product deactivated.");
                            await Promise.all([loadAdminProductsTab(), qc().loadProducts(), qc().loadCategories()]);
                        } catch (err) {
                            qc().showToast(err.message, "error");
                        }
                    }
                });
                return;
            }

            const orderBtn = e.target.closest("[data-admin-update-order]");
            if (orderBtn) {
                const orderId = orderBtn.dataset.adminUpdateOrder;
                const orderNum = orderBtn.dataset.orderNum;
                const select = document.querySelector(`[data-admin-status-select="${orderId}"]`);
                const nextStatus = select.value;

                const performUpdate = async () => {
                    try {
                        await qc().apiFetch(`/api/orders/admin/${orderId}/status`, {
                            method: "PUT",
                            body: JSON.stringify({ status: nextStatus })
                        });
                        qc().showToast(`Order ${orderNum} updated to ${nextStatus}.`, "success");
                        await qc().loadProducts();
                        if (!document.getElementById("adminTab-dashboard").classList.contains("hidden")) {
                            await loadAdminDashboard();
                        }
                        if (!document.getElementById("adminTab-orders").classList.contains("hidden")) {
                            await loadAdminOrdersTab();
                        }
                    } catch (err) {
                        qc().showToast(err.message, "error");
                    }
                };

                if (nextStatus === "CANCELLED") {
                    qc().openConfirmDialog({
                        title: `Cancel Order ${orderNum}?`,
                        message: "Cancelling this order restores all items back into product inventory and records STOCK_RESTORED movements.",
                        confirmLabel: "Cancel Order & Restore Stock",
                        onConfirm: performUpdate
                    });
                } else {
                    await performUpdate();
                }
                return;
            }

            const userBtn = e.target.closest("[data-toggle-user-id]");
            if (userBtn) {
                const uid = userBtn.dataset.toggleUserId;
                const nextActive = userBtn.dataset.toggleUserNext === "true";
                const uname = userBtn.dataset.toggleUserName;
                qc().openConfirmDialog({
                    title: `${nextActive ? "Activate" : "Suspend"} ${uname}?`,
                    message: nextActive
                        ? "This restores sign-in access for this user account."
                        : "Suspended users cannot authenticate or place new orders.",
                    confirmLabel: nextActive ? "Activate Account" : "Suspend Account",
                    onConfirm: async () => {
                        try {
                            await qc().apiFetch(`/api/admin/customers/${uid}/status`, {
                                method: "PUT",
                                body: JSON.stringify({ active: nextActive })
                            });
                            qc().showToast(`Account ${nextActive ? "activated" : "suspended"}.`, "success");
                            await loadAdminCustomersTab();
                        } catch (err) {
                            qc().showToast(err.message, "error");
                        }
                    }
                });
            }
        });

        document.getElementById("refreshMovementsBtn").addEventListener("click", loadInventoryMovementsTable);
        document.getElementById("adminOrderStatusFilter").addEventListener("change", renderFilteredAdminOrders);
        document.getElementById("reportDaysSelect").addEventListener("change", loadAdminReportsTab);
    });
})();