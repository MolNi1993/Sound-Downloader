// Runs on the pages of BigSoundBank that the user sees. On the site's own download page a form fetches the
// file: sent by the user's tap or by the page itself. Android's browser view cannot save such an answer,
// so the same form is sent here and the answer goes to the app. The form stays exactly as the page made it.
(() => {
  if (window.soundDownloaderForms) return;
  window.soundDownloaderForms = true;
  const here = () => location.pathname.endsWith('/download.php');
  const take = (form) => {
    const app = window.soundDownloader;
    if (app.caught) return;
    app.caught = true;
    const action = new URL(form.getAttribute('action') || location.href, location.href).href;
    app.start('file', action, { form: Object.fromEntries(new FormData(form)), referer: location.href });
  };
  document.addEventListener('submit', (event) => {
    if (!here()) return;
    event.preventDefault();
    take(event.target);
  }, true);
  const send = HTMLFormElement.prototype.submit;
  HTMLFormElement.prototype.submit = function () {
    if (here()) take(this); else send.call(this);
  };
})();
