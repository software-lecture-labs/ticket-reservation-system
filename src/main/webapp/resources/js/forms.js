// Aynı formun art arda iki kez gönderilmesini engeller. Buton devre dışı bırakılmaz;
// bırakılsaydı tarayıcı buton adını göndermez ve Faces eylemi çalıştırmazdı.
document.addEventListener('submit', (event) => {
  const form = event.target;
  if (form.dataset.sent === 'true') {
    event.preventDefault();
    return;
  }
  form.dataset.sent = 'true';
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
  document.querySelectorAll('[data-toggle]').forEach((button) => {
    button.hidden = false;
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
  });
});
