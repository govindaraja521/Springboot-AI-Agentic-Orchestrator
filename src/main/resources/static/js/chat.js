(() => {
    const $ = (id) => document.getElementById(id);
    const els = {
        customer: $("customer"), messages: $("messages"), scroller: $("scroller"), welcome: $("welcome"), form: $("form"),
        input: $("input"), send: $("send"), newChat: $("newChat"), conversations: $("conversations"), faults: $("faults"),
        chips: $("chips"), rail: $("rail"), menuBtn: $("menuBtn"), scrim: $("scrim"),
        avatar: $("avatar"), whoName: $("whoName"), whoMeta: $("whoMeta")
    };
    const state = { customerId: null, conversationId: null, busy: false, name: "" };
    const DOMAINS = ["profile", "accounts", "cards", "transactions", "statements", "payments", "disputes"];
    const TILES = [
        { icon: "\u20B9", color: "#1b3f86", title: "Accounts and balance", desc: "See balances, limits and account details.", q: "Show my account details and balance" },
        { icon: "\u25A4", color: "#7c3aed", title: "Credit cards", desc: "Limits, available credit and due dates.", q: "List my credit cards with available credit and payment due dates" },
        { icon: "!", color: "#b42318", title: "Failed transactions", desc: "What failed in the last 30 days.", q: "Show all my failed transactions from the last 30 days" },
        { icon: "\u21BA", color: "#0f8a5f", title: "Refund check", desc: "Find failed payments not yet refunded.", q: "Which failed transactions haven't been refunded?" },
        { icon: "\u2197", color: "#b45309", title: "Spending insights", desc: "Monthly totals by category.", q: "Analyze my spending over the last three months" },
        { icon: "\u2630", color: "#0e7490", title: "Latest statement", desc: "Summary and PDF download.", q: "Show my latest credit card statement" }
    ];
    const CHIPS = [
        "Show my profile, all my bank accounts and credit cards", "Why did my payment fail?", "Show my last five transactions",
        "Find duplicate transactions", "Show transactions above 10000", "Update my residential address to Hyderabad",
        "Block my credit card ending in 1234", "Do I have any open disputes?", "Show my profile, accounts, cards and transactions"
    ];

    /* ---------- helpers ---------- */
    const api = async (url, opts) => {
        const res = await fetch(url, opts);
        const body = await res.json().catch(() => ({}));
        if (!res.ok || body.success === false) throw new Error(body.error || ("Request failed (" + res.status + ")"));
        return body.data;
    };
    const post = (url, data) => api(url, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(data || {}) });
    const esc = (s) => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
    const inr = new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR", maximumFractionDigits: 2 });
    const human = (k) => String(k).replace(/([a-z0-9])([A-Z])/g, "$1 $2").replace(/_/g, " ").replace(/^./, (c) => c.toUpperCase());
    const clean = (t) => String(t || "").replace(/\n*\[?(Internal context|Data (used|behind))[\s\S]*$/, "").trim();

    /* ---------- markdown ---------- */
    function inline(s) {
        const keep = [];
        const hold = (html) => { keep.push(html); return "\u0000" + (keep.length - 1) + "\u0000"; };
        s = String(s);
        s = s.replace(/\[([^\]]+)\]\(((?:https?:\/\/|\/api\/)[^)\s]+)\)/g, (m, t, u) =>
            hold('<a href="' + esc(u) + '" target="_blank" rel="noopener">' + esc(t) + "</a>"));
        s = s.replace(/(^|[\s(])(\/api\/statements\/[^\s)<]+)/g, (m, p, u) =>
            p + hold('<a class="dl" href="' + esc(u) + '" target="_blank" rel="noopener">\u2B07 Download statement (PDF)</a>'));
        s = esc(s);
        s = s.replace(/`([^`]+)`/g, "<code>$1</code>").replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>").replace(/(^|[^*])\*([^*\s][^*]*)\*/g, "$1<em>$2</em>");
        return s.replace(/\u0000(\d+)\u0000/g, (m, i) => keep[+i]);
    }

    function md(src) {
        const lines = clean(src).split("\n");
        let html = "", i = 0, list = null;
        const close = () => { if (list) { html += "</" + list + ">"; list = null; } };
        const cells = (l) => l.trim().replace(/^\||\|$/g, "").split("|").map((c) => c.trim());
        while (i < lines.length) {
            const line = lines[i];
            if (/^```/.test(line)) {
                close();
                const buf = [];
                i++;
                while (i < lines.length && !/^```/.test(lines[i])) buf.push(lines[i++]);
                i++;
                html += "<pre>" + esc(buf.join("\n")) + "</pre>";
                continue;
            }
            if (/^\s*\|.*\|\s*$/.test(line) && i + 1 < lines.length && /^\s*\|[\s:|-]+\|\s*$/.test(lines[i + 1])) {
                close();
                html += '<div class="tbl"><table><thead><tr>' + cells(line).map((c) => "<th>" + inline(c) + "</th>").join("") + "</tr></thead><tbody>";
                i += 2;
                while (i < lines.length && /^\s*\|.*\|\s*$/.test(lines[i])) {
                    html += "<tr>" + cells(lines[i]).map((c) => "<td>" + inline(c) + "</td>").join("") + "</tr>";
                    i++;
                }
                html += "</tbody></table></div>";
                continue;
            }
            const h = line.match(/^\s{0,3}(#{1,4})\s+(.*)$/);
            const ul = line.match(/^\s*[-*\u2022]\s+(.*)$/);
            const ol = line.match(/^\s*\d+[.)]\s+(.*)$/);
            if (h) { close(); html += "<h" + (h[1].length + 1) + ">" + inline(h[2]) + "</h" + (h[1].length + 1) + ">"; }
            else if (/^\s*(-{3,}|\*{3,})\s*$/.test(line)) { close(); html += "<hr>"; }
            else if (ul || ol) {
                const kind = ul ? "ul" : "ol";
                if (list !== kind) { close(); html += "<" + kind + ">"; list = kind; }
                html += "<li>" + inline((ul || ol)[1]) + "</li>";
            } else if (line.trim() === "") close();
            else { close(); html += "<p>" + inline(line) + "</p>"; }
            i++;
        }
        close();
        return html;
    }

    /* ---------- structured data ---------- */
    const GOOD = ["SUCCESS", "COMPLETED", "ACTIVE", "VERIFIED", "REFUNDED", "AUTO_REVERSED", "RESOLVED_IN_FAVOUR", "CREDIT", "NOT_APPLICABLE"];
    const BAD = ["FAILED", "BLOCKED", "REJECTED", "EXPIRED", "NOT_REFUNDED", "RESOLVED_REJECTED", "FROZEN", "CLOSED"];
    const WARN = ["PENDING", "REQUESTED", "REVERSAL_PENDING", "PENDING_REVERSAL", "UNDER_REVIEW", "REFUND_IN_PROGRESS", "DORMANT", "REFUND_REJECTED"];
    const INFO = ["OPEN", "REVERSED", "APPROVED", "DEBIT", "WITHDRAWN"];

    function fmt(key, v) {
        if (v === null || v === undefined || v === "") return "-";
        if (typeof v === "boolean") return v ? "Yes" : "No";
        if (typeof v === "number") {
            if (/percent/i.test(key)) return esc(v + "%");
            if (/(amount|balance|limit|credit|outstanding|due|spend|debits|credits|total|price|fee)/i.test(key) && !/(count|day|months?)$/i.test(key)) {
                return '<span class="money' + (v < 0 ? " neg" : "") + '">' + esc(inr.format(v)) + "</span>";
            }
            return esc(v);
        }
        if (typeof v === "string") {
            if (/url$/i.test(key) && v.startsWith("/api/")) return '<a href="' + esc(v) + '" target="_blank" rel="noopener">Download PDF</a>';
            if (/^\d{4}-\d{2}-\d{2}T/.test(v)) {
                const d = new Date(v);
                return esc(d.toLocaleString("en-IN", { day: "2-digit", month: "short", year: "numeric", hour: "2-digit", minute: "2-digit" }));
            }
            if (/^\d{4}-\d{2}-\d{2}$/.test(v)) {
                return esc(new Date(v + "T00:00:00").toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" }));
            }
            if (/^[A-Z][A-Z_]+$/.test(v)) {
                const c = GOOD.includes(v) ? "ok" : BAD.includes(v) ? "bad" : WARN.includes(v) ? "warn" : INFO.includes(v) ? "info" : "";
                return '<span class="pill ' + c + '">' + esc(human(v.toLowerCase())) + "</span>";
            }
            if (/(number|reference)$/i.test(key) || /^X{4}/.test(v)) return '<span class="mono">' + esc(v) + "</span>";
            return esc(v);
        }
        return compact(v);
    }

    function compact(v) {
        if (Array.isArray(v)) return v.map((x) => (x && typeof x === "object" ? compact(x) : esc(x))).join(", ") || "-";
        return Object.keys(v).filter((k) => v[k] !== null && typeof v[k] !== "object")
            .map((k) => esc(human(k)) + ": " + fmt(k, v[k])).join(" \u00B7 ") || "-";
    }

    const isScalar = (v) => v === null || typeof v !== "object";

    function table(rows) {
        const cols = [];
        rows.slice(0, 30).forEach((r) => Object.keys(r).forEach((k) => { if (!cols.includes(k) && r[k] !== null && !/^(customerId)$/.test(k)) cols.push(k); }));
        let h = '<div class="tbl"><table><thead><tr>' + cols.map((c) => "<th>" + esc(human(c)) + "</th>").join("") + "</tr></thead><tbody>";
        rows.forEach((r) => { h += "<tr>" + cols.map((c) => "<td>" + fmt(c, r[c]) + "</td>").join("") + "</tr>"; });
        return h + "</tbody></table></div>";
    }

    function value(v, depth) {
        if (Array.isArray(v)) {
            if (!v.length) return '<div class="msg-note" style="color:#66728a">Nothing to show.</div>';
            return v.every((x) => x && typeof x === "object" && !Array.isArray(x)) ? table(v) : "<div>" + compact(v) + "</div>";
        }
        if (v && typeof v === "object") {
            const keys = Object.keys(v).filter((k) => v[k] !== null && k !== "customerId");
            const scalars = keys.filter((k) => isScalar(v[k]));
            let h = scalars.length ? '<div class="kv">' + scalars.map((k) => "<div><small>" + esc(human(k)) + "</small><b>" + fmt(k, v[k]) + "</b></div>").join("") + "</div>" : "";
            keys.filter((k) => !isScalar(v[k])).forEach((k) => {
                const child = v[k];
                if (!Array.isArray(child) && Object.values(child).every(isScalar)) {
                    h += "<h5>" + esc(human(k)) + '</h5><div class="kv">' + Object.keys(child).filter((x) => child[x] !== null)
                        .map((x) => "<div><small>" + esc(human(x)) + "</small><b>" + fmt(x, child[x]) + "</b></div>").join("") + "</div>";
                } else if (depth < 3) h += "<h5>" + esc(human(k)) + "</h5>" + value(child, depth + 1);
            });
            return h;
        }
        return "<div>" + fmt("", v) + "</div>";
    }

    function dataPanel(items) {
        const shown = (items || []).filter((d) => d.data !== null && d.data !== undefined);
        if (!shown.length) return null;
        const det = document.createElement("details");
        det.className = "data";
        det.open = shown.length === 1;
        let body = "";
        shown.forEach((d) => { body += "<section><h5>" + esc(human(d.tool.replace(/^(get|find|list)/, ""))) + "</h5>" + value(d.data, 0) + "</section>"; });
        det.innerHTML = "<summary>Details from your accounts <span>" + shown.length + " section" + (shown.length > 1 ? "s" : "") + "</span></summary><div class=\"body\">" + body + "</div>";
        return det;
    }

    /* ---------- chat rendering ---------- */
    function scroll() { els.scroller.scrollTop = els.scroller.scrollHeight; }

    function addUser(text) {
        const row = document.createElement("div");
        row.className = "row user";
        row.innerHTML = '<div class="col"><div class="bubble"></div></div>';
        row.querySelector(".bubble").textContent = text;
        els.messages.appendChild(row);
        scroll();
    }

    function addAssistant(text) {
        const row = document.createElement("div");
        row.className = "row assistant";
        row.innerHTML = '<div class="av">B</div><div class="col"><div class="status-line" hidden></div><div class="bubble"></div></div>';
        els.messages.appendChild(row);
        const col = row.querySelector(".col");
        const bubble = row.querySelector(".bubble");
        if (text !== undefined) bubble.innerHTML = md(text);
        scroll();
        return { col, bubble, status: row.querySelector(".status-line") };
    }

    function decorate(col, resp) {
        if (resp.unavailableServices && resp.unavailableServices.length) {
            const b = document.createElement("div");
            b.className = "banner";
            b.textContent = "Some information is unavailable right now: " + resp.unavailableServices.join(", ") + ". The rest of your answer is complete.";
            col.appendChild(b);
        }
        const panel = dataPanel(resp.data);
        if (panel) col.appendChild(panel);
        if (resp.toolsCalled && resp.toolsCalled.length) {
            const t = document.createElement("div");
            t.className = "trace";
            resp.toolsCalled.forEach((c) => {
                const bad = ["UNAVAILABLE", "FAILED", "INVALID", "UNKNOWN_TOOL"].includes(c.status);
                const chip = document.createElement("span");
                chip.className = "chip" + (bad ? " bad" : c.status === "AWAITING_CONFIRMATION" ? " wait" : "");
                chip.textContent = human(c.tool.replace(/^(get|find|list)/, "")) + " \u00B7 " + c.durationMs + " ms" + (bad ? " \u00B7 " + c.status.toLowerCase() : "");
                t.appendChild(chip);
            });
            col.appendChild(t);
        }
        (resp.pendingActions || []).forEach((p) => col.appendChild(confirmCard(p)));
    }

    function confirmCard(p) {
        const pv = p.preview || {};
        const box = document.createElement("div");
        box.className = "confirm";
        let rows = "";
        Object.keys(pv).forEach((k) => {
            if (["action", "effect", "cardId"].includes(k)) return;
            const v = pv[k];
            rows += "<dt>" + esc(human(k)) + "</dt><dd>" + (isScalar(v) ? fmt(k, v) : compact(v)) + "</dd>";
        });
        box.innerHTML = "<h4>" + esc(pv.action || human(p.tool)) + '</h4><div class="sub">Needs your confirmation. Nothing has changed yet.</div><dl>' + rows + "</dl>" +
            (pv.effect ? '<p style="margin:0 0 12px;font-size:13px;color:#66728a">' + esc(pv.effect) + "</p>" : "") +
            '<div class="actions"><button class="btn primary" data-act="confirm">Confirm</button><button class="btn" data-act="cancel">Cancel</button></div>';
        box.querySelectorAll("button").forEach((b) => b.addEventListener("click", async () => {
            box.querySelectorAll("button").forEach((x) => (x.disabled = true));
            try {
                const r = await post("/api/chat/approvals/" + p.approvalId + "/" + b.dataset.act + "?customerId=" + encodeURIComponent(state.customerId));
                box.remove();
                const m = addAssistant(r.answer);
                decorate(m.col, r);
                loadConversations();
                scroll();
            } catch (e) {
                box.insertAdjacentHTML("beforeend", '<div class="msg-note">' + esc(e.message) + "</div>");
            }
        }));
        return box;
    }

    function setBusy(b) { state.busy = b; els.send.disabled = b; els.input.disabled = b; }

    function showWelcome(on) {
        els.welcome.style.display = on ? "" : "none";
    }

    async function ask(text) {
        text = (text || "").trim();
        if (!text || state.busy) return;
        setBusy(true);
        showWelcome(false);
        addUser(text);
        els.input.value = "";
        const a = addAssistant();
        a.bubble.innerHTML = '<span class="dots"><span></span><span></span><span></span></span>';
        let streamed = "", done = null, started = false;
        try {
            const res = await fetch("/api/chat/stream", {
                method: "POST", headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ customerId: state.customerId, conversationId: state.conversationId, message: text })
            });
            if (!res.ok || !res.body) throw new Error("Request failed (" + res.status + ")");
            const reader = res.body.getReader(), dec = new TextDecoder();
            let buf = "";
            for (;;) {
                const { value: chunk, done: end } = await reader.read();
                if (end) break;
                buf += dec.decode(chunk, { stream: true });
                let idx;
                while ((idx = buf.indexOf("\n\n")) >= 0) {
                    const raw = buf.slice(0, idx);
                    buf = buf.slice(idx + 2);
                    let name = "message";
                    const data = [];
                    raw.split("\n").forEach((l) => {
                        if (l.startsWith("event:")) name = l.slice(6).trim();
                        else if (l.startsWith("data:")) data.push(l.slice(5).replace(/^ /, ""));
                    });
                    const payload = data.join("\n");
                    if (name === "status") {
                        a.status.hidden = false;
                        a.status.innerHTML = '<span class="spin"></span>' + esc(payload);
                    } else if (name === "token") {
                        streamed += payload;
                        started = true;
                        a.bubble.innerHTML = md(streamed);
                        scroll();
                    } else if (name === "done") done = JSON.parse(payload);
                    else if (name === "error") throw new Error(payload);
                }
            }
            if (!done) throw new Error("The connection closed before the answer was complete.");
            a.status.remove();
            a.bubble.innerHTML = md(done.answer);
            state.conversationId = done.conversationId;
            decorate(a.col, done);
            loadConversations();
        } catch (e) {
            a.status.remove();
            a.bubble.innerHTML = "<p>" + esc(e.message) + "</p>";
        } finally {
            setBusy(false);
            els.input.focus();
            scroll();
        }
    }

    /* ---------- sidebar, customers, conversations ---------- */
    async function loadCustomers() {
        const list = await api("/api/ui/customers");
        els.customer.innerHTML = list.map((c) => '<option value="' + esc(c.customerId) + '">' + esc(c.customerId + " \u00B7 " + c.name) + "</option>").join("");
        state.customerId = list.length ? list[0].customerId : null;
    }

    async function loadProfile() {
        const p = await api("/api/customers/" + encodeURIComponent(state.customerId));
        state.name = p.fullName;
        els.avatar.textContent = p.fullName.split(" ").map((x) => x[0]).slice(0, 2).join("");
        els.whoName.textContent = p.fullName;
        els.whoMeta.textContent = human(String(p.segment).toLowerCase()) + " \u00B7 KYC " + String(p.kycStatus).toLowerCase();
    }

    async function loadConversations() {
        const list = await api("/api/chat/conversations?customerId=" + encodeURIComponent(state.customerId));
        els.conversations.innerHTML = "";
        if (!list.length) els.conversations.innerHTML = '<li class="empty">No conversations yet</li>';
        list.forEach((c) => {
            const li = document.createElement("li");
            li.textContent = c.title || c.id;
            li.title = c.title || c.id;
            if (c.id === state.conversationId) li.className = "active";
            li.addEventListener("click", () => openConversation(c.id));
            els.conversations.appendChild(li);
        });
    }

    async function openConversation(id) {
        const msgs = await api("/api/chat/conversations/" + id + "/messages?customerId=" + encodeURIComponent(state.customerId));
        state.conversationId = id;
        els.messages.innerHTML = "";
        showWelcome(false);
        msgs.forEach((m) => (m.role === "user" ? addUser(m.content) : addAssistant(m.content)));
        closeRail();
        loadConversations();
    }

    function greeting() {
        const h = new Date().getHours();
        const part = h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
        const first = (state.name || "").split(" ")[0];
        els.welcome.innerHTML = "<h2>" + part + (first ? ", <span>" + esc(first) + "</span>" : "") + "</h2><p>How can I help with your banking today?</p>";
        const grid = document.createElement("div");
        grid.className = "tiles";
        TILES.forEach((t) => {
            const b = document.createElement("button");
            b.type = "button";
            b.className = "tile";
            b.innerHTML = '<div class="ic" style="background:' + t.color + '">' + esc(t.icon) + "</div><b>" + esc(t.title) + '</b><span class="d">' + esc(t.desc) + "</span>";
            b.addEventListener("click", () => ask(t.q));
            grid.appendChild(b);
        });
        els.welcome.appendChild(grid);
    }

    function newChat() {
        state.conversationId = null;
        els.messages.innerHTML = "";
        greeting();
        showWelcome(true);
        loadConversations();
        closeRail();
        els.input.focus();
    }

    async function loadFaults() {
        const active = await api("/api/admin/faults");
        els.faults.innerHTML = "";
        DOMAINS.forEach((d) => {
            const l = document.createElement("label");
            const cb = document.createElement("input");
            cb.type = "checkbox";
            cb.checked = active.includes(d);
            cb.addEventListener("change", () => post("/api/admin/faults/" + d + "?enabled=" + cb.checked));
            l.appendChild(cb);
            l.appendChild(document.createTextNode(d));
            els.faults.appendChild(l);
        });
    }

    const openRail = () => { els.rail.classList.add("open"); els.scrim.classList.add("show"); };
    const closeRail = () => { els.rail.classList.remove("open"); els.scrim.classList.remove("show"); };

    els.form.addEventListener("submit", (e) => { e.preventDefault(); ask(els.input.value); });
    els.newChat.addEventListener("click", newChat);
    els.menuBtn.addEventListener("click", openRail);
    els.scrim.addEventListener("click", closeRail);
    els.customer.addEventListener("change", async () => { state.customerId = els.customer.value; await loadProfile(); newChat(); });
    CHIPS.forEach((s) => {
        const b = document.createElement("button");
        b.type = "button";
        b.textContent = s;
        b.addEventListener("click", () => ask(s));
        els.chips.appendChild(b);
    });

    (async () => {
        await loadCustomers();
        await loadProfile();
        await loadFaults();
        newChat();
    })().catch((e) => { showWelcome(false); addAssistant("Could not start: " + e.message); });
})();