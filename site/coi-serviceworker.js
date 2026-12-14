/* Adds the headers a browser needs before it will run a multi-thread
   WebAssembly model. GitHub Pages cannot set those headers itself.
   credentialless still allows the model file to be read from Hugging Face. */
(function () {
  var COEP = "credentialless";
  var COOP = "same-origin";

  if (typeof window === "undefined") {
    self.addEventListener("install", function () {
      self.skipWaiting();
    });
    self.addEventListener("activate", function (event) {
      event.waitUntil(self.clients.claim());
    });
    self.addEventListener("fetch", function (event) {
      if (event.request.cache === "only-if-cached" && event.request.mode !== "same-origin") {
        return;
      }
      // Model files are downloaded from Hugging Face. Re-fetching those
      // requests inside the worker makes the hub answer 405, so leave them
      // to the page. Same-origin files still get the isolation headers.
      var requestUrl = new URL(event.request.url);
      if (requestUrl.origin !== self.location.origin) {
        return;
      }
      event.respondWith(
        fetch(event.request).then(function (response) {
          if (response.status === 0) return response;
          var headers = new Headers(response.headers);
          headers.set("Cross-Origin-Embedder-Policy", COEP);
          headers.set("Cross-Origin-Opener-Policy", COOP);
          return new Response(response.body, {
            status: response.status,
            statusText: response.statusText,
            headers: headers,
          });
        })
      );
    });
    return;
  }

  if (!navigator.serviceWorker || window.crossOriginIsolated) return;
  var script = document.currentScript && document.currentScript.src;
  if (!script) return;
  navigator.serviceWorker.register(script).then(function () {
    function reloadOnce() {
      if (sessionStorage.getItem("coi-reloaded")) return;
      sessionStorage.setItem("coi-reloaded", "1");
      window.location.reload();
    }
    if (navigator.serviceWorker.controller) {
      if (!window.crossOriginIsolated) reloadOnce();
    } else {
      navigator.serviceWorker.addEventListener("controllerchange", reloadOnce);
    }
  });
})();
