// D-068: tema aleasă (localStorage „p21-theme”) se pune pe <html> înaintea primei afișări, ca
// ecranul să nu clipească. Fișier separat, nu script inline, pentru un CSP viitor (Q-035).
// Aceeași logică ca readTheme/applyTheme din src/theme.ts.
(function () {
  try {
    var t = window.localStorage.getItem('p21-theme');
    if (t === 'light' || t === 'dark') document.documentElement.setAttribute('data-theme', t);
  } catch (e) {
    // Fără acces la stocare: „Ca sistemul”.
  }
})();
