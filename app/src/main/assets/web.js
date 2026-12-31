// Runs inside the built-in browser on an otherwise empty page of the site. Requests made here belong to
// the browser: it attaches the session by itself, and the app only receives the answers. The app asks
// for them with take(); nothing on the page can call into the app.
(() => {
  if (window.soundDownloader) return;
  const jobs = new Map();
  const AHEAD = 4 * 1024 * 1024; // how much may be waiting to be collected
  const PIECE = 512 * 1024;

  const base64 = (parts, size) => {
    const all = new Uint8Array(size);
    let at = 0;
    for (const part of parts) { all.set(part, at); at += part.length; }
    let text = '';
    for (let i = 0; i < size; i += 0x8000) text += String.fromCharCode.apply(null, all.subarray(i, i + 0x8000));
    return btoa(text);
  };

  const run = async (job, url, options) => {
    try {
      const init = { credentials: 'same-origin', cache: 'no-store', signal: job.abort.signal, headers: options.headers || {} };
      if (options.referer) init.referrer = options.referer;
      if (options.form) { init.method = 'POST'; init.body = new URLSearchParams(options.form); }
      const answer = await fetch(url, init);
      const header = (name) => answer.headers.get(name) || '';
      job.info = {
        code: answer.status, url: answer.url, type: header('content-type'), length: header('content-length'),
        encoding: header('content-encoding'), disposition: header('content-disposition'),
        retry: header('retry-after'), challenge: header('cf-mitigated')
      };
      const reader = answer.body ? answer.body.getReader() : null;
      while (reader) {
        const { done, value } = await reader.read();
        if (done) break;
        job.waiting.push(value);
        job.size += value.length;
        while (job.size > AHEAD) await new Promise((go) => { job.go = go; });
      }
    } catch (error) {
      job.error = String(error);
    }
    job.end = true;
  };

  window.soundDownloader = {
    start(id, url, options) {
      const job = { abort: new AbortController(), waiting: [], size: 0, go: null, info: null, end: false, error: '' };
      jobs.set(id, job);
      run(job, url, options);
      return true;
    },
    take(id) {
      const job = jobs.get(id);
      if (!job) return { info: null, data: '', end: true, error: 'unknown job' };
      const parts = [];
      let size = 0;
      while (job.waiting.length && size < PIECE) {
        const part = job.waiting.shift();
        parts.push(part);
        size += part.length;
      }
      job.size -= size;
      if (job.go && job.size <= AHEAD) { const go = job.go; job.go = null; go(); }
      const end = job.end && !job.waiting.length;
      if (end) jobs.delete(id);
      return { info: job.info, data: size ? base64(parts, size) : '', end, error: end ? job.error : '' };
    },
    stop(id) {
      const job = jobs.get(id);
      if (!job) return false;
      job.abort.abort();
      if (job.go) job.go();
      jobs.delete(id);
      return true;
    }
  };
})();
