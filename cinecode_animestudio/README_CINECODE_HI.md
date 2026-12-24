# CineCode Anime Studio — Android और Desktop गाइड

यह मॉड्यूल ओपन-सोर्स **`animeStudio` (v0.6.2, MIT लाइसेंस)** पर आधारित है (भारी `156 MB` डेमो वीडियो हटाकर केवल **`~12 MB` मुख्य सोर्स कोड** जोड़ा गया है ताकि मोबाइल डेटा और फ़ोन स्टोरेज सुरक्षित रहे)।

## 1. Android पर उपयोग (4GB RAM फ़ोन)
* **AI स्किल्स (तुरंत तैयार):** ऐप के अंदर `cinecode-animestudio-studio` (`796 KB`) और प्लगइन स्टोर में `cinecode-animestudio` सीधे चलते हैं।
* **विज़ुअल एडिटर (WebView):** `apps/desktop/src/host/index.ts` पहले से बिना Tauri के `createMemoryHost()` में चलता है। `android_webview_bridge/mobile-responsive.css` मोबाइल टच लेआउट देता है और `web-svg-export.js` बिना Rust या `@resvg/resvg-js` के सीधे Canvas से PNG/WebM एक्सपोर्ट करता है।

## 2. Desktop पर उपयोग (Windows / macOS / Linux)
* पूरा **Tauri v2** डेस्कटॉप सोर्स `cinecode_animestudio/apps/desktop/` में मौजूद है।
* GitHub पर **Actions → AnimeStudio Cross-Platform Build (Android Web + Desktop)** चलाएँ (या लोकल पीसी पर `pnpm install && pnpm --dir apps/desktop tauri:build`) — इससे Windows (`.exe`/`.msi`), macOS (`.dmg`), Linux (`.AppImage`/`.deb`/`.rpm`) और Android WebView बंडल (`.zip`) सब क्लाउड पर अपने आप बन जाते हैं।

## 3. डिफ़ॉल्ट नियम व श्रेय
* मूल इंजन: `Copyright (c) 2026 Dener Fernandes` (`MIT License`, फ़ाइल: `LICENSE`)।
* **CineCode-AI** डिफ़ॉल्ट: बिना सबटाइटल साफ़ विज़ुअल फ़्रेम, श्रीराम जी की क्लोन्ड आवाज़ (`KikiVoice.ai`) समर्थन, और बिना अनुमति कोई Termux पैकेज इंस्टॉल नहीं।
