// Aynı formun art arda iki kez gönderilmesini engeller. Buton devre dışı bırakılmaz;
// bırakılsaydı tarayıcı buton adını göndermez ve Faces eylemi çalıştırmazdı.
document.addEventListener('submit', (event) => {
  const form = event.target;
  if (form.dataset.sent === 'true') {
    event.preventDefault();
    return;
  }
  form.dataset.sent = 'true';
  if (!event.defaultPrevented) {
    showBusy(form, event.submitter);
  }
});

// Sayfa yenilenene kadar gönderimin sürdüğü gösterilir. Düğmenin değeri değiştirilmez.
function showBusy(form, button) {
  form.setAttribute('aria-busy', 'true');
  if (!button) {
    return;
  }
  button.classList.add('is-busy');
  if (form.method === 'post') {
    const note = document.createElement('p');
    note.className = 'busy-note';
    note.setAttribute('role', 'status');
    button.after(note);
    note.textContent = 'Gönderiliyor…';
  }
}

// Üstteki açılır menüler dışarı tıklanınca veya Escape ile kapanır.
const HEADER_MENUS = '.category-menu[open], .account-menu[open]';

function closeMenusOutside(target) {
  document.querySelectorAll(HEADER_MENUS).forEach((menu) => {
    if (!menu.contains(target)) {
      menu.open = false;
    }
  });
}

document.addEventListener('click', (event) => closeMenusOutside(event.target));
document.addEventListener('focusin', (event) => closeMenusOutside(event.target));
document.addEventListener('keydown', (event) => {
  if (event.key !== 'Escape') {
    return;
  }
  document.querySelectorAll(HEADER_MENUS).forEach((menu) => {
    const hadFocus = menu.contains(document.activeElement);
    menu.open = false;
    if (hadFocus) {
      menu.querySelector('summary').focus();
    }
  });
});

// Parola alanını gösterip gizler.
document.addEventListener('click', (event) => {
  const button = event.target.closest('[data-toggle]');
  if (!button) {
    return;
  }
  const input = document.getElementById(button.dataset.toggle);
  const show = input.type === 'password';
  input.type = show ? 'text' : 'password';
  button.setAttribute('aria-pressed', String(show));
});

function setRule(element, text, state) {
  element.textContent = text;
  element.classList.toggle('rule-ok', state === true);
  element.classList.toggle('rule-no', state === false);
}

// Yalnız yönlendirme amaçlıdır; asıl parola denetimi sunucudaki serviste yapılır.
function showPasswordRules() {
  document.querySelectorAll('input[data-rule]').forEach((input) => {
    const rule = document.getElementById(input.dataset.rule);
    if (input.dataset.match) {
      const first = document.getElementById(input.dataset.match);
      if (input.value === '') {
        setRule(rule, '', null);
      } else {
        const same = input.value === first.value;
        setRule(rule, same ? 'Parolalar eşleşiyor' : 'Parolalar henüz eşleşmiyor', same);
      }
      return;
    }
    // Sunucu karakterleri kod noktası olarak sayar; aynı sayım kullanılır.
    const length = Array.from(input.value).length;
    const minimum = Number(rule.dataset.min);
    if (length === 0) {
      setRule(rule, 'En az 15, en fazla 128 karakter.', null);
    } else if (length < minimum) {
      setRule(rule, `${length} / ${minimum} karakter`, null);
    } else {
      setRule(rule, 'Uzunluk şartı sağlandı', true);
    }
  });
}

document.addEventListener('input', showPasswordRules);
document.addEventListener('DOMContentLoaded', () => {
  document.querySelectorAll('[data-toggle], [data-seat-keys]').forEach((element) => {
    element.hidden = false;
  });
});

// Sunucunun hatalı işaretlediği alanlar mesajlarına bağlanır ve ilkine odaklanılır.
document.addEventListener('DOMContentLoaded', () => {
  const invalid = document.querySelectorAll('.is-invalid');
  invalid.forEach((input) => {
    const error = document.getElementById(`${input.id}-error`);
    if (error) {
      const described = input.getAttribute('aria-describedby');
      input.setAttribute('aria-describedby', described ? `${described} ${error.id}` : error.id);
    }
  });
  if (invalid.length > 0) {
    invalid[0].focus();
  }
});

// Geri tuşuyla dönülen sayfada form yeniden kullanılabilir.
window.addEventListener('pageshow', () => {
  document.querySelectorAll('form[data-sent]').forEach((form) => {
    delete form.dataset.sent;
    form.removeAttribute('aria-busy');
  });
  document.querySelectorAll('.is-busy').forEach((button) => button.classList.remove('is-busy'));
  document.querySelectorAll('.busy-note').forEach((note) => note.remove());
});

// Koltuk seçimi: özet, adet ve toplam anlık güncellenir. Adet ve çakışma denetimi sunucudadır.
const SEAT_LIMIT = 10;

function updateSeatSummary() {
  const summary = document.querySelector('[data-seat-summary]');
  if (!summary) {
    return;
  }
  const selected = Array.from(document.querySelectorAll('input[name="seat"]:checked'), (box) => box.value);
  summary.querySelector('.seat-chips').replaceChildren(...selected.map((number) => {
    const item = document.createElement('li');
    item.textContent = number;
    return item;
  }));
  summary.querySelector('[data-seat-count]').textContent = String(selected.length);
  const price = Number(summary.dataset.price);
  const money = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  summary.querySelector('[data-seat-total]').textContent = price === 0
    ? 'Ücretsiz' : `${money.format(price * selected.length)} TL`;
  const quantity = document.getElementById('booking:quantity');
  if (quantity) {
    quantity.value = String(Math.max(1, selected.length));
  }
  const barText = document.querySelector('[data-seat-bar-text]');
  if (barText) {
    barText.textContent = `${selected.length} koltuk · ${summary.querySelector('[data-seat-total]').textContent}`;
  }
  placeSeatBar();
}

// Alt çubuk, koltuk seçiliyken ve özet henüz ekranın altındayken gösterilir; forma ulaşınca onu örtmez.
function placeSeatBar() {
  const bar = document.querySelector('[data-seat-bar]');
  if (!bar) {
    return;
  }
  const panelTop = document.querySelector('.booking-panel').getBoundingClientRect().top;
  const selected = document.querySelector('input[name="seat"]:checked');
  bar.hidden = !selected || panelTop < window.innerHeight;
}

window.addEventListener('scroll', placeSeatBar, { passive: true });
window.addEventListener('resize', placeSeatBar);
document.addEventListener('click', (event) => {
  if (!event.target.closest('[data-seat-bar-go]')) {
    return;
  }
  const name = document.getElementById('booking:name');
  name.focus({ preventScroll: true });
  name.scrollIntoView({ block: 'center' });
});

document.addEventListener('change', (event) => {
  const box = event.target;
  if (!box.matches('input[name="seat"]')) {
    return;
  }
  const limit = document.querySelector('[data-seat-limit]');
  if (box.checked && document.querySelectorAll('input[name="seat"]:checked').length > SEAT_LIMIT) {
    box.checked = false;
    limit.textContent = `En fazla ${SEAT_LIMIT} koltuk seçebilirsin.`;
  } else {
    limit.textContent = '';
  }
  updateSeatSummary();
});
window.addEventListener('pageshow', updateSeatSummary);

// Koltuk kutusunda Enter formu göndermez; seçim bittiyse bilet sahibi bilgilerine geçer.
document.addEventListener('keydown', (event) => {
  if (event.key !== 'Enter' || !event.target.matches('input[name="seat"]')) {
    return;
  }
  event.preventDefault();
  if (document.querySelector('input[name="seat"]:checked')) {
    document.getElementById('booking:name').focus();
  } else {
    document.querySelector('[data-seat-limit]').textContent = 'Önce Boşluk tuşuyla bir koltuk seç.';
  }
});

// Geri sayım yalnız rezervasyondan sonra, sunucunun verdiği son tarihten gösterilir.
document.addEventListener('DOMContentLoaded', () => {
  const countdown = document.querySelector('[data-expires]');
  if (!countdown) {
    return;
  }
  // Date en fazla milisaniye hassasiyeti bekler.
  const deadline = Date.parse(countdown.dataset.expires.replace(/(\.\d{3})\d+/, '$1'));
  if (Number.isNaN(deadline)) {
    return;
  }
  let timer = null;
  const tick = () => {
    const left = Math.max(0, Math.floor((deadline - Date.now()) / 1000));
    const clock = `${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}`;
    countdown.textContent = left > 0 ? clock : 'Süre doldu';
    if (left === 0) {
      clearInterval(timer);
    }
  };
  countdown.closest('[data-countdown-row]').hidden = false;
  tick();
  timer = setInterval(tick, 1000);
});
