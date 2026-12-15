"use strict";
const $ = (s) => document.querySelector(s),
  N = window.Native;
let db,
  books = [],
  page = "home",
  previous = "home",
  book,
  lines = [],
  live = {},
  filter = "Tümü",
  query = "",
  modal = "",
  draft,
  recording = false,
  toastTimer;
const esc = (t) =>
  String(t ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#39;");
const ico = (n) => '<i aria-hidden="true" data-lucide="' + n + '"></i>';
const btn = (key, body, cls = "", label = "") =>
  '<button type="button" data-a="' +
  esc(key) +
  '" class="' +
  cls +
  '" ' +
  (label ? 'aria-label="' + esc(label) + '"' : "") +
  ">" +
  body +
  "</button>";
const icon = (key, n, label, cls = "") =>
  btn(key, ico(n), "iconbtn " + cls, label);
const opt = (key, t, r = "") =>
  btn(
    key,
    "<span>" + esc(t) + "</span><small>" + esc(r) + "</small>",
    "option",
  );
const fmt = (x) => {
  let n = Math.max(0, Math.floor(x / 1000));
  return Math.floor(n / 60) + ":" + String(n % 60).padStart(2, "0");
};
const duration = (x) =>
  x < 60000
    ? fmt(x)
    : Math.floor(x / 3600000)
      ? Math.floor(x / 3600000) + " sa " + (Math.floor(x / 60000) % 60) + " dk"
      : Math.floor(x / 60000) + " dk";
function clearToast() {
  clearTimeout(toastTimer);
  $("#toast").textContent = "";
}
function toast(text) {
  $("#toast").textContent = text;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => ($("#toast").textContent = ""), 3300);
}
function paint() {
  lucide.createIcons();
}
function refresh() {
  db = JSON.parse(N.library());
  books = db.books.sort((a, b) => (b.at || b.added) - (a.at || a.added));
  document.documentElement.classList.toggle("dark", db.dark);
  if (book) book = find(book.id);
}
function prefs() {
  N.settings(db.dark, db.goal, db.speed);
  document.documentElement.classList.toggle("dark", db.dark);
}
const find = (id) => books.find((b) => b.id === id);
const percent = (b) =>
  b.done
    ? 100
    : Math.min(
        99,
        Math.floor(
          (100 * (b.i + Math.min(0.99, b.ms / (b.duration / b.count)))) /
            b.count,
        ),
      );
const track = (b) =>
  '<span class="track"><b style="width:' + percent(b) + '%"></b></span>';
function chIdx(b, i = b.i) {
  let k = b.chapters.length - 1;
  while (k > 0 && b.chapters[k].i > i) k--;
  return k;
}
const chName = (b) => b.chapters[chIdx(b)].title;
function cover(b) {
  if (["custom", "page"].includes(b.cover) && b[b.cover])
    return (
      '<span class="cover"><img alt="' +
      esc(b.title) +
      '" src="/' +
      (b.cover === "custom" && b.coverDraft
        ? b.coverDraft
        : b.id + "/" + (b.cover === "custom" && b.alternateCover ? "custom2" : b.cover) + ".jpg") +
      "?v=3-" +
      (b.revision || 0) +
      '"></span>'
    );
  return (
    '<span class="cover type">' +
    ico("audio-lines") +
    "<b>" +
    esc(b.title) +
    "</b><span>" +
    esc(b.author) +
    "</span></span>"
  );
}
function tile(b, rail = false) {
  return btn(
    "open:" + b.id,
    cover(b) +
      (rail
        ? track(b)
        : '<span class="row small">' +
          (b.done
            ? "Bitti " + ico("check")
            : b.at
              ? track(b) + "%" + percent(b)
              : "Başlanmadı") +
          "</span>"),
    "tile",
    b.title,
  );
}
function empty(t, d, add = false) {
  return (
    '<div class="empty">' +
    ico("book-open") +
    "<h2>" +
    esc(t) +
    "</h2><p>" +
    esc(d) +
    "</p>" +
    (add ? btn("add", ico("plus") + "PDF ekle", "primary") : "") +
    "</div>"
  );
}
function home() {
  const h = books.filter((b) => b.at && !b.done).sort((a, b) => b.at - a.at);
  const b = h[0] || books.find((b) => !b.done) || books[0];
  let s =
    '<header><div class="brand row">' +
    ico("audio-lines") +
    'Dinle Bi’ Sayfa</div><div class="row">' +
    icon("theme", db.dark ? "sun" : "moon", "Tema değiştir") +
    icon("add", "plus", "PDF ekle", "round") +
    "</div></header>";
  if (!b)
    return (
      s +
      empty(
        "İlk kitabını ekle",
        "Metni seçilebilen bir PDF ekle. Kitabın ve sesi telefonunda kalır.",
        true,
      )
    );
  s +=
    '<div class="hero">' +
    btn("open:" + b.id, cover(b), "front", b.title) +
    "<h1>" +
    esc(b.title) +
    "</h1><p>" +
    esc(b.author) +
    "</p>" +
    btn(
      "start:" + b.id,
      ico("play") + (b.done ? "Baştan dinle" : b.at ? "Devam et" : "Dinle"),
      "primary",
    ) +
    "<small>" +
    esc(chName(b)) +
    " · " +
    (b.done
      ? "Bitti"
      : b.at
        ? "%" + percent(b) + " tamamlandı"
        : b.pages + " sayfa") +
    "</small></div>";
  const rest = h.length > 1 ? h.slice(1) : books.filter((x) => x !== b);
  return (
    s +
    (rest.length
      ? '<div class="row between"><h2>' +
        (h.length > 1 ? "Son dinlediklerin" : "Kitaplığından") +
        "</h2>" +
        btn("library", "Tümü " + ico("chevron-right"), "small") +
        '</div><div class="rail">' +
        rest.map((x) => tile(x, true)).join("") +
        "</div>"
      : "")
  );
}
function searchKey(text) {
  return text.toLocaleLowerCase("tr").normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "").replaceAll("ı", "i").trim();
}
function result() {
  const list = books.filter(
    (b) =>
      (({
        Tümü: true,
        "Devam eden": b.at && !b.done,
        Favoriler: b.favorite,
        Bitenler: b.done,
        Okunacak: !b.at,
      })[filter] ||
        filter === "@" + b.collection) &&
      searchKey([b.title, b.author].join(" ")).includes(searchKey(query)),
  );
  return list.length
    ? '<div class="grid">' + list.map((b) => tile(b)).join("") + "</div>"
    : empty("Kitap bulunamadı", "Aramayı veya filtreyi değiştir.");
}
function library() {
  const filters = [
    "Tümü",
    "Devam eden",
    "Favoriler",
    "Bitenler",
    "Okunacak",
    ...new Set(
      books.filter((b) => b.collection).map((b) => "@" + b.collection),
    ),
  ];
  if (!filters.includes(filter)) filter = "Tümü";
  return (
    "<header><h1>Kitaplığım</h1>" +
    btn("add", ico("plus") + " PDF ekle") +
    "</header>" +
    (books.length
      ? '<label class="search row">' +
        ico("search") +
        '<input id="query" placeholder="Kitap veya yazar ara" value="' +
        esc(query) +
        '"><button type="button" id="clearQuery" aria-label="Aramayı temizle" data-a="clearQuery"' +
        (query ? "" : " hidden") + ">" + ico("x") + '</button></label><div class="tabs">' +
        filters
          .map((f, i) =>
            btn(
              "filter:" + encodeURIComponent(f),
              esc(f.replace(/^@/, "")),
              filter === f ? "on" : "",
            ),
          )
          .join("") +
        '</div><div id="results">' +
        result() +
        "</div>"
      : empty("Kitaplığın boş", "Birden fazla PDF seçebilirsin.", true))
  );
}
function mini() {
  const b =
    find(live.id) ||
    books.filter((b) => b.at && !b.done).sort((a, b) => b.at - a.at)[0];
  if (!b || b.done || page === "player" || page === "home") return "";
  return (
    '<div class="mini">' +
    cover(b) +
    btn(
      "open:" + b.id,
      esc(b.title) +
        "<br><small>" +
        esc(chName(b)) +
        " · %" +
        percent(b) +
        "</small>",
      "flex",
    ) +
    icon(
      "mini:" + b.id,
      live.running ? "pause" : "play",
      "Dinle veya duraklat",
      "round primary",
    ) +
    track(b) +
    "</div>"
  );
}
function nav() {
  return (
    "<nav>" +
    [
      ["home", "house", "Ana sayfa"],
      ["library", "library-big", "Kitaplık"],
      ["notes", "bookmark", "Ayraçlar"],
      ["stats", "chart-no-axes-column", "İstatistik"],
    ]
      .map(([k, i, t]) => btn(k, ico(i) + t, page === k ? "on" : ""))
      .join("") +
    "</nav>"
  );
}
function render() {
  $("main").innerHTML =
    '<section class="' +
    page +
    '">' +
    { home, library, notes, stats, player }[page]() +
    "</section>" +
    (page === "player" ? "" : mini() + nav());
  paint();
  if (page === "player") sync();
}
function show(key, title, html) {
  modal = key;
  $("main").setAttribute("inert", "");
  $("#modal").innerHTML =
    '<div class="sheet" role="dialog" aria-modal="true" aria-labelledby="sheetTitle"><header><h2 id="sheetTitle">' +
    esc(title) +
    "</h2>" +
    icon("close", "x", "Kapat", "round") +
    "</header>" +
    html +
    "</div>";
  paint();
}
function closeSheet() {
  if (modal === "edit" && draft.coverDraft) N.discardCover(draft.coverDraft);
  modal = "";
  $("main").removeAttribute("inert");
  $("#modal").innerHTML = "";
}
function goBack() {
  if (recording) {
    N.voice(book.id, 0, 0);
    return;
  }
  if (modal === "license") return voices();
  if (modal) return closeSheet();
  if (page === "library" && (query || filter !== "Tümü")) {
    query = "";
    filter = "Tümü";
    return render();
  }
  if (page === "home") return N.exit();
  navigate(page === "player" ? previous : "home");
}
function navigate(p) {
  closeSheet();
  refresh();
  page = p;
  render();
}
function imported(id, n) {
  query = "";
  filter = "Tümü";
  navigate("library");
  if (id && n === 1 && find(id)) edit(find(id), true);
}
function edit(b, added = false) {
  draft = { ...b };
  show(
    "edit",
    added ? "Kitap eklendi" : "Kitap bilgileri",
    '<div class="col"><div class="preview">' +
      cover(draft) +
      '</div><label>Kitap adı<input id="title" maxlength="160" value="' +
      esc(b.title) +
      '"></label><label>Yazar<input id="author" placeholder="İsteğe bağlı" maxlength="120" value="' +
      esc(b.author) +
      '"></label><label>Koleksiyon<input id="collection" maxlength="60" placeholder="İsteğe bağlı" value="' +
      esc(b.collection) +
      '"></label><label>Kapak · isteğe bağlı<select id="cover">' +
      [
        ["type", "Başlıktan oluştur"],
        ["page", "PDF kapağı veya ilk sayfa"],
        ["custom", "Seçtiğim görsel"],
      ]
        .filter(([k]) => k === "type" || b[k])
        .map(
          ([k, t]) =>
            '<option value="' +
            k +
            '" ' +
            (b.cover === k ? "selected" : "") +
            ">" +
            t +
            "</option>",
        )
        .join("") +
      "</select></label>" +
      btn("pick", ico("image") + "Galeriden kapak seç") +
      btn("save", "Kaydet", "primary") +
      "</div>",
  );
}
function form() {
  for (const k of ["title", "author", "collection", "cover"])
    draft[k] = $("#" + k).value.trim();
}
function customReady(id, coverDraft) {
  if (modal !== "edit" || draft.id !== id) return N.discardCover(coverDraft);
  if (draft.coverDraft) N.discardCover(draft.coverDraft);
  form();
  edit({ ...draft, custom: true, cover: "custom", coverDraft, revision: Date.now() });
}
function saveBook(b) {
  if (!N.save(b.id, JSON.stringify(b))) { refresh(); return false; }
  refresh();
  closeSheet();
  render();
  return true;
}
function openBook(id, start = false) {
  if (page !== "player") previous = page;
  refresh();
  const selected = find(id);
  if (!selected) return toast("Kitap bulunamadı.");
  const content = JSON.parse(N.parts(id));
  if (!content.length) return toast("Metin açılamadı. PDF dosyasını kontrol et.");
  book = selected;
  lines = content;
  page = "player";
  closeSheet();
  render();
  if (start) N.play(id, -1, 0);
  return true;
}
document.addEventListener("input", (e) => {
  if (e.target.id === "query") {
    query = e.target.value;
    $("#results").innerHTML = result();
    $("#clearQuery").hidden = !query;
    paint();
  }
  if (e.target.id === "searchText") textResults();
  if (["cover", "title", "author"].includes(e.target.id)) {
    form();
    $(".preview").innerHTML = cover(draft);
    paint();
  }
});
document.addEventListener("click", (e) => {
  if (e.target.id === "modal" && !recording) return closeSheet();
  const target = e.target.closest("button[data-a]");
  if (!target) return;
  clearToast();
  const [k, v] = target.dataset.a.split(":");
  if (k === "close") return goBack();
  if (["home", "library", "notes", "stats"].includes(k)) return navigate(k);
  if (k === "theme") {
    db.dark = !db.dark;
    prefs();
    render();
    return;
  }
  if (k === "add") return N.pick("");
  if (k === "pick") return N.pick(draft.id);
  if (k === "save") {
    form();
    if (!draft.title) return toast("Kitap adını yaz");
    saveBook(draft);
    if (!modal) toast("Kitap bilgileri kaydedildi");
    return;
  }
  if (k === "clearQuery") {
    query = "";
    $("#query").value = "";
    $("#clearQuery").hidden = true;
    $("#results").innerHTML = result();
    paint();
    return $("#query").focus();
  }
  if (k === "filter") {
    filter = decodeURIComponent(v);
    render();
    $(".tabs .on").scrollIntoView({ block: "nearest", inline: "nearest" });
    return;
  }
  if (k === "open" || k === "start") return openBook(v, k === "start");
  if (k === "mini")
    return live.running ? N.control("pause", 0) : N.play(v, -1, 0);
  action(k, v);
});
function current() {
  return live.id === book.id;
}
function player() {
  return (
    "<header>" +
    icon("close", "chevron-down", "Geri") +
    '<span class="eyebrow">DİNLE Bİ’ SAYFA</span>' +
    icon("fav", "heart", "Favoriler", book.favorite ? "on" : "") +
    "</header>" +
    btn("edit", cover(book), "art", "Kapak ve kitap bilgileri") +
    '<div class="row between"><div class="flex"><h1 class="title">' +
    esc(book.title) +
    "</h1><p>" +
    esc(book.author) +
    "</p></div>" +
    icon("note", "bookmark", "Ayraç veya not ekle", "round") +
    "</div>" +
    '<button class="small meta" id="chapter" data-a="chapters"></button><input id="seek" aria-label="Bölüm konumu" type="range" min="0" step="100"><div class="row between times"><span id="pos"></span><span id="remain"></span></div>' +
    '<div class="controls">' +
    icon("prev", "skip-back", "Önceki bölüm") +
    btn(
      "skip:-15000",
      ico("rotate-ccw") + "<span>15</span>",
      "jump",
      "15 saniye geri",
    ) +
    '<button id="play" data-a="toggle" class="primary play" aria-label="Dinle veya duraklat"></button>' +
    btn(
      "skip:15000",
      ico("rotate-cw") + "<span>15</span>",
      "jump",
      "15 saniye ileri",
    ) +
    icon("next", "skip-forward", "Sonraki bölüm") +
    "</div>" +
    '<div class="tools">' +
    btn("speed", "<b>" + String(db.speed).replace(".", ",") + "×</b>Hız") +
    btn("voices", "<b>" + esc(db.speaker) + "</b>Ses", "", "Anlatıcı seç") +
    btn("chapters", ico("list-music") + "Bölümler") +
    btn("text", ico("book-open") + "Metin") +
    btn("sleep", ico("moon") + '<span id="timer">Uyku</span>') +
    "</div>" +
    '<div class="row between">' +
    btn("edit", ico("pencil") + "Kitabı düzenle", "small") +
    '<button class="small" data-a="chapters" id="prepared">' +
    esc(live.progress || "") +
    "</button>" +
    btn("note", ico("mic") + "Not al", "small") +
    "</div>"
  );
}
const startOf = (k) => book.chapters[k]?.i ?? lines.length;
function sum(a, b) {
  let ms = 0;
  for (let k = a; k < b; k++) ms += lines[k].ms;
  return ms;
}
let dragging = false;
function sync() {
  if (!lines.length) return;
  let k = chIdx(book),
    from = startOf(k),
    to = startOf(k + 1),
    total = sum(from, to);
  let pos = book.done ? total : sum(from, book.i) + book.ms;
  let playing = current() && live.running;
  let kind = playing ? "pause" : "play";
  const el = $("#play");
  el.setAttribute("aria-busy", String(!!(playing && live.waiting)));
  if (el.dataset.kind !== kind) {
    el.dataset.kind = kind;
    el.setAttribute("aria-label", playing ? "Duraklat" : "Dinle");
    el.innerHTML = ico(kind);

    paint();
  }
  const preparing = playing && (live.seeking || live.waiting);
  $("#chapter").classList.toggle("is-waiting", !!preparing);
  $("#chapter").textContent =
    playing && live.seeking ? "Seçilen konum hazırlanıyor…" : playing && live.waiting
      ? live.bufferLabel || "Ses hazırlanıyor…"
      : book.done
        ? "Kitap tamamlandı"
        : chName(book) + " · s. " + lines[book.i].p;
  if (!dragging) {
    $("#seek").max = total;
    $("#seek").value = pos;
  }
  const shown = dragging ? +$("#seek").value : pos;
  $("#pos").textContent = fmt(shown);
  $("#remain").textContent =
    "−" +
    fmt((total - shown) / db.speed) +
    "  ·  Kitap ≈ " +
    duration((total - shown + sum(to, lines.length)) / db.speed);
  $("#timer").textContent =
    current() && live.timer
      ? live.timer === -1
        ? "Bölüm sonu"
        : live.timer + " dk"
      : "Uyku";
  if (modal === "text" && !$("#searchText").value && lines[book.i].s) {
    const r = $('.read[data-a="jump:' + book.i + '"]');
    if (!r || !r.classList.contains("active")) {
      textResults();
      $(".read.active")?.scrollIntoView({ block: "center" });
    }
    const active = $(".read.active");
    if (active && current() && live.ends.length) {
      let w = live.ends.findIndex((x) => x > book.ms);
      if (active.dataset.word != w) {
        active.dataset.word = w;
        active.innerHTML = lines[book.i].s
          .split(" ")
          .map((t, i) => (i === w ? "<mark>" + esc(t) + "</mark>" : esc(t)))
          .join(" ");
      }
    }
  }
}
function update(s) {
  const changed =
    live.id !== s.id ||
    live.running !== s.running ||
    live.i !== s.i ||
    live.done !== s.done ||
    live.waiting !== s.waiting;
  const was = live.progress;
  live = s;
  if (was !== s.progress) {
    if ($("#prepared")) $("#prepared").textContent = s.progress || "";
    if ($("#preparedSheet")) $("#preparedSheet").textContent = s.progress || "";
    if (modal === "chapters" && !!was !== !!s.progress) chapters();
  }
  if (page === "player") {
    if (current()) {
      Object.assign(book, { i: s.i, ms: s.ms, done: s.done });
      if (s.ends.length) {
        lines[s.i].ms = s.ends[s.ends.length - 1];
        lines[s.i].ready = true;
      }
    }
    sync();
  } else if (changed && !modal && !query) {
    refresh();
    render();
  }
}
function jump(i, ms = 0) {
  N.play(book.id, i, ms);
  if (modal !== "text") closeSheet();
}
function seek(ms, from, to) {
  let i = from;
  while (i < to - 1 && ms >= lines[i].ms) ms -= lines[i++].ms;
  jump(i, Math.min(Math.max(0, ms), lines[i].ms - 1));
}
document.addEventListener("input", (e) => {
  if (e.target.id === "seek") {
    dragging = true;
    sync();
  }
});
document.addEventListener("change", (e) => {
  if (e.target.id === "seek") {
    dragging = false;
    const k = chIdx(book);
    seek(+e.target.value, startOf(k), startOf(k + 1));
  }
});
function chapters() {
  lines = JSON.parse(N.parts(book.id));
  show(
    "chapters",
    "Bölümler",
    btn("newChapter", ico("plus") + "Buradan bölüm başlat", "on") +
      (live.progress
        ? '<div id="preparedSheet" class="small">' +
          esc(live.progress) +
          "</div>" +
          btn("cancel", "Hazırlamayı durdur", "option")
        : "") +
      book.chapters
        .map((c, k) => {
          let end = startOf(k + 1),
            ready = lines.slice(c.i, end).every((l) => !l.s || l.ready);
          return (
            '<div class="row option">' +
            btn(
              "jump:" + c.i,
              '<div class="flex">' +
                esc(c.title) +
                "<small>Sayfa " +
                lines[c.i].p +
                " · " +
                (ready ? "" : "≈ ") +
                duration(sum(c.i, end) / db.speed) +
                (k === chIdx(book) ? " · Buradasın" : "") +
                "</small></div>",
              "flex " + (k === chIdx(book) ? "on" : ""),
            ) +
            (ready
              ? ico("check")
              : icon("prepare:" + k, "download", "Bölümü önceden hazırla")) +
            icon("once:" + c.i, "circle-stop", "Yalnızca bu bölüm") +
            "</div>"
          );
        })
        .join("") +
      '<p class="small">İndirme simgesi sesi önceden hazırlar. Durdurma simgesi yalnızca seçilen bölümü oynatır.</p>',
  );
}
function textResults() {
  const q = searchKey($("#searchText").value);
  const a = Math.max(0, book.i - 10),
    b = Math.min(lines.length, book.i + 25);
  let html = "",
    n = 0;
  for (let i = q ? 0 : a; i < (q ? lines.length : b) && n < 120; i++) {
    if (!lines[i].s || !searchKey(lines[i].s).includes(q))
      continue;
    if (q || i === a || lines[i].p !== lines[i - 1]?.p)
      html += '<p class="small">Sayfa ' + lines[i].p + "</p>";
    html +=
      btn(
        "jump:" + i,
        esc(lines[i].s),
        "read " + (book.i === i ? "active" : ""),
      ) + " ";
    n++;
  }
  $("#textResults").innerHTML = (html || "Eşleşme yok.") + (n === 120 ? '<p class="small">İlk 120 sonuç gösteriliyor. Daha fazla ayrıntı yazarak aramayı daraltabilirsin.</p>' : "");
}
function voices() {
  const options = [
    ["DFKI", "Piper Türkçe"],
    ["EMA", "EMA Lightning"],
    ["F1", "Kadın 1"],
    ["M1", "Erkek 1"],
    ["F2", "Kadın 2"],
    ["M2", "Erkek 2"],
  ];
  show(
    "voices",
    "Anlatıcı",
    options
      .map(([code, name]) =>
        opt(
          "voice:" + code,
          code === "EMA" ? name : code + " · " + name,
          db.speaker === code
            ? "Seçili"
            : code === "DFKI" ? "Varsayılan" : code === "EMA"
              ? "Hızlı"
              : "Supertonic 3",
        ),
      )
      .join("") +
      opt("auto", "Arka planda hazırla", db.automatic ? "Açık" : "Kapalı") +
      '<p class="small">Oynatınca bu bölümün kalanı ve sonraki bölüm hazırlanır. Ses değişince sıra durur, hazır kayıtlar saklanır. DFKI ve Supertonic için kelime takibi yaklaşık gösterilir. DFKI Türkçe ses verisi · DFKI OT, CC BY-NC-SA 4.0.</p>' +
      opt("license", "Supertonic kullanım koşulları", "Open RAIL-M") +
      '<p class="small">F1, M1, F2 ve M2 sesleri için Ek A dahil model lisansındaki kullanım kısıtlamaları geçerlidir.</p>',
  );
}
function action(k, v) {
  switch (k) {
    case "toggle":
      return current() && live.running
        ? N.control("pause", 0)
        : N.play(book.id, -1, 0);
    case "skip":
      return current()
        ? N.control("skip", +v)
        : seek(sum(0, book.i) + book.ms + +v, 0, lines.length);
    case "prev":
      return jump(startOf(Math.max(0, chIdx(book) - 1)));
    case "next":
      return chIdx(book) + 1 < book.chapters.length
        ? jump(startOf(chIdx(book) + 1))
        : toast("Son bölümdesin");
    case "jump":
      return jump(+v);
    case "fav":
      book.favorite = !book.favorite;
      if (!saveBook(book)) return;
      return toast(book.favorite ? "Favorilere eklendi" : "Favorilerden çıkarıldı");
    case "edit":
      return edit(book);
    case "voices":
      return voices();
    case "license":
      return show(
        "license",
        "Supertonic 3",
        opt("voices", "Anlatıcılara dön") +
          '<pre class="license">' +
          esc(N.license()) +
          "</pre>",
      );
    case "auto":
      db.automatic = !db.automatic;
      N.automatic(db.automatic);
      return voices();
    case "voice":
      if (db.speaker === v) return closeSheet();
      N.choose(v);
      db.speaker = v;
      lines = JSON.parse(N.parts(book.id));
      live.ends = [];
      closeSheet();
      render();
      return toast(v + " seçildi");
    case "speed":
      return show(
        k,
        "Dinleme hızı",
        [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2, 2.5, 3]
          .map((x) => opt("rate:" + x, String(x).replace(".", ",") + "×", x === db.speed ? "Seçili" : ""))
          .join(""),
      );
    case "rate":
      db.speed = +v;
      prefs();
      closeSheet();
      const label = document.querySelector('[data-a="speed"] b');
      if (label) label.textContent = String(db.speed).replace(".", ",") + "×";
      return sync();
    case "chapters":
      return chapters();
    case "once":
      N.play(book.id, +v, -2);
      closeSheet();
      return toast("Bölüm sonunda duracak");
    case "newChapter":
      return show(
        k,
        "Bölüm ekle",
        '<div class="col"><input id="name" placeholder="Bölüm adı"><p>Sayfa ' +
          lines[book.i].p +
          " · " +
          esc(lines[book.i].s) +
          "</p>" +
          btn("chapterSave", "Kaydet", "primary") +
          "</div>",
      );
    case "chapterSave": {
      let t = $("#name").value.trim();
      if (!t) return toast("Bölüm adını yaz");
      book.chapters = book.chapters
        .filter((c) => c.i !== book.i)
        .concat({ i: book.i, title: t })
        .sort((a, b) => a.i - b.i);
      return saveBook(book);
    }
    case "prepare":
      N.prepare(book.id, startOf(+v), startOf(+v + 1));
      toast("Bölüm hazırlama sırasına eklendi");
      return closeSheet();
    case "cancel":
      N.cancel();
      toast("Hazırlık durduruldu. Hazır sesler korundu.");
      return closeSheet();
    case "sleep":
      return show(
        k,
        "Uyku zamanlayıcısı",
        [15, 30, 45, 60, -1, 0]
          .map((x) =>
            opt(
              "timer:" + x,
              x === -1 ? "Bölüm sonu" : x === 0 ? "Kapalı" : x + " dakika",
            ),
          )
          .join(""),
      );
    case "timer":
      if (!current() || !live.running) return toast("Önce kitabı oynat");
      N.control("timer", +v);
      return closeSheet();
    case "text":
      show(
        k,
        "Kitap metni",
        '<input id="searchText" placeholder="Kitapta ara"><div id="textResults"></div>',
      );
      textResults();
      $(".read.active")?.scrollIntoView({ block: "center" });
      return;
    default:
      return noteAction(k, v);
  }
}
let startY;
document.addEventListener(
  "touchstart",
  (e) => {
    startY =
      e.target.closest(".player") && !e.target.closest("input")
        ? e.touches[0].clientY
        : null;
  },
  { passive: true },
);
document.addEventListener(
  "touchend",
  (e) => {
    if (!modal && startY !== null && startY - e.changedTouches[0].clientY > 70)
      chapters();
    startY = null;
  },
  { passive: true },
);
function noteAction(k, v) {
  if (k === "note") {
    if (live.running) N.control("pause", 0);
    return show(
      "note",
      "Ayraç ve not",
      '<div class="col"><p>' +
        esc(lines[book.i].s) +
        '</p><textarea id="memo" placeholder="İsteğe bağlı not"></textarea>' +
        btn("mark", "Ayracı kaydet", "primary") +
        btn("record", ico("mic") + "Sesli not kaydet") +
        "</div>",
    );
  }
  if (k === "mark") {
    if (!N.mark(
      book.id,
      book.i,
      book.ms,
      $("#memo").value.trim() || lines[book.i].s,
    )) return;
    closeSheet();
    toast("Ayraç kaydedildi");
  }
  if (k === "record") return N.voice(book.id, book.i, book.ms);
  const m = db.notes[+v];
  if (k === "restore") {
    if (!find(m.id)) return toast("Bu ayraçtaki kitap bulunamadı.");
    if (openBook(m.id) === true) jump(m.i, m.ms);
  }
  if (k === "listen") N.listen(m.id, m.file);
  if (k === "remove") {
    return show("deleteNote", "Ayraç silinsin mi?",
      '<div class="col"><p>Bu işlem geri alınamaz.</p>' +
      btn("confirmRemove:" + v, "Ayracı sil", "primary") + btn("close", "Vazgeç") + "</div>");
  }
  if (k === "confirmRemove") {
    N.removeNote(+v);
    navigate("notes");
  }
  if (k === "goal") {
    db.goal = +v;
    prefs();
    render();
  }
}
function recordState(on) {
  recording = on;
  if (on)
    show(
      "record",
      "Ses kaydı",
      btn("record", ico("square") + "Durdur ve kaydet", "primary"),
    );
  else {
    closeSheet();
    refresh();
  }
}
function notes() {
  return (
    "<header><h1>Ayraçlar</h1></header>" +
    (db.notes.length
      ? db.notes
          .map(
            (m, i) =>
              '<div class="option row">' +
              btn(
                "restore:" + i,
                '<div class="flex">' +
                  esc(m.text) +
                  "<small>" +
                  esc(find(m.id)?.title) +
                  " · " +
                  new Date(m.date).toLocaleDateString("tr") +
                  "</small></div>",
                "flex",
              ) +
              (m.file ? icon("listen:" + i, "play", "Notu dinle") : "") +
              icon("remove:" + i, "trash-2", "Ayracı sil") +
              "</div>",
          )
          .reverse()
          .join("")
      : empty(
          "Henüz ayraç yok",
          "Dinlediklerini kaydetmek için oynatıcıdaki ayraç simgesine dokun.",
        ))
  );
}
function stats() {
  const date = new Date(),
    key = () =>
      [
        date.getFullYear(),
        String(date.getMonth() + 1).padStart(2, "0"),
        String(date.getDate()).padStart(2, "0"),
      ].join("");
  const today = key(),
    ms = db.days[today] || 0,
    month = today.slice(0, 6);
  let streak = 0;
  if (!ms) date.setDate(date.getDate() - 1);
  while (db.days[key()]) {
    streak++;
    date.setDate(date.getDate() - 1);
  }
  return (
    '<header><h1>İstatistik</h1></header><div class="col"><h2>Bugün ' +
    duration(ms) +
    '</h2><div><span class="track"><b style="width:' +
    Math.min(100, ms / (db.goal * 600)) +
    '%"></b></span></div><p>Günlük hedef · ' +
    db.goal +
    ' dk</p><div class="tabs">' +
    [10, 15, 20, 30, 45, 60]
      .map((x) => btn("goal:" + x, x + " dk", x === db.goal ? "on" : ""))
      .join("") +
    '</div><div class="option">Dinleme serisi · ' +
    streak +
    ' gün</div><div class="option">Bu ay biten kitap · ' +
    books.filter((b) => b.finish.startsWith(month)).length +
    '</div><div class="option">Toplam süre · ' +
    duration(Object.values(db.days).reduce((x, y) => x + y, 0)) +
    "</div></div>"
  );
}
refresh();
render();
setInterval(() => {
  if (!document.hidden) N.status();
}, 350);
document.addEventListener("visibilitychange", () => {
  if (!document.hidden && !modal) {
    refresh();
    render();
  }
});
