(function () {
  if (typeof window === "undefined") return;

  window.androidBridge = window.androidBridge || { postMessage: function () {} };

  var pendingPromises = new Map();
  var listeners = new Map();
  var nextCallId = 1;
  var nextListenerId = 1;

  var methodList = [
    { name: "getApiStatus", rtype: "promise" },
    { name: "testAndSaveGeminiKey", rtype: "promise" },
    { name: "completeApiSetup", rtype: "promise" },
    { name: "deleteGeminiKey", rtype: "promise" },
    { name: "openOfficialApiPage", rtype: "promise" },
    { name: "readClipboard", rtype: "promise" },
    { name: "requestMicrophonePermission", rtype: "promise" },
    { name: "startGemini", rtype: "promise" },
    { name: "sendGeminiAudio", rtype: "promise" },
    { name: "sendGeminiVideo", rtype: "promise" },
    { name: "sendGeminiText", rtype: "promise" },
    { name: "sendToolResponse", rtype: "promise" },
    { name: "stopGemini", rtype: "promise" },
    { name: "consolidateMemories", rtype: "promise" },
    { name: "listLaunchableApps", rtype: "promise" },
    { name: "resolveContacts", rtype: "promise" },
    { name: "createConfirmation", rtype: "promise" },
    { name: "executeAction", rtype: "promise" },
    { name: "startBackgroundMode", rtype: "promise" },
    { name: "stopBackgroundMode", rtype: "promise" },
    { name: "addListener", rtype: "callback" },
    { name: "removeListener", rtype: "promise" }
  ];

  var Cap = window.Capacitor || {};
  Cap.PluginHeaders = [{ name: "MyraaNative", methods: methodList }];

  Cap.nativePromise = function (pluginName, methodName, options) {
    return new Promise(function (resolve, reject) {
      var host = window._CineCodeMyraa;
      if (!host || typeof host.invoke !== "function") {
        reject(new Error("CineCode MYRAA native bridge is unavailable."));
        return;
      }
      var id = "c_" + (nextCallId++);
      pendingPromises.set(id, { resolve: resolve, reject: reject });
      try {
        host.invoke(id, String(pluginName || "MyraaNative"), String(methodName), JSON.stringify(options || {}));
      } catch (err) {
        pendingPromises.delete(id);
        reject(err instanceof Error ? err : new Error(String(err)));
      }
    });
  };

  Cap.nativeCallback = function (_pluginName, methodName, options, callback) {
    var eventName = options && options.eventName ? String(options.eventName) : "";
    if (methodName === "addListener") {
      var cbId = "l_" + (nextListenerId++);
      if (!listeners.has(eventName)) listeners.set(eventName, new Map());
      listeners.get(eventName).set(cbId, callback);
      return cbId;
    }
    if (methodName === "removeListener") {
      var targetId = options && options.callbackId ? String(options.callbackId) : "";
      var bucket = listeners.get(eventName);
      if (bucket && targetId) bucket.delete(targetId);
      return null;
    }
    return null;
  };

  window.Capacitor = Cap;

  window.__cinecodeMyraaResolve = function (callId, ok, payload) {
    var entry = pendingPromises.get(callId);
    if (!entry) return;
    pendingPromises.delete(callId);
    if (ok) {
      entry.resolve(payload || {});
    } else {
      var msg = (payload && payload.message) ? payload.message : (typeof payload === "string" ? payload : "Native call failed");
      entry.reject(new Error(msg));
    }
  };

  window.__cinecodeMyraaEmit = function (eventName, payload) {
    var bucket = listeners.get(String(eventName));
    if (!bucket) return;
    bucket.forEach(function (fn) {
      try {
        fn(payload || {});
      } catch (e) {
        console.warn("[MyraaBridge] listener error:", e);
      }
    });
  };
})();
