# CineCode-AI Google Drive Storage Pool (`1` / `3` / `5` / `6+` खाते)

- कोई भी निजी `Gmail`, `Folder ID` या `OAuth Client ID` रिपो में हार्डकोड नहीं है।
- हर यूज़र का डेटा उसी के फ़ोन में `AES-256-GCM` एन्क्रिप्टेड और लोकल `0600` फ़ाइल (`$HOME/.config/cinecode/drive_pool.json`) में सेव होता है।

## 1. बिना `OAuth` के तुरंत उपयोग (लिंक / `Folder ID` पेस्ट)
1. ऐप में `Settings` → **`Google Drive Storage Pool`** खोलें।
2. `लाइट (1 खाता)` / `बैलेंस्ड (3 खाते)` / `प्रो (5 खाते)` चुनें (या `+ अतिरिक्त ड्राइव` जोड़ें)।
3. यदि स्थानीय स्टार्टर फ़ोल्डर बनाना हो तो:
   `python3 cinecode_gdrive_pool/drive_pool_manager.py make-local-tree ./starter_drive`
4. फ़ोल्डर को Google Drive में अपलोड कर उसका शेयर लिंक या `Folder ID` ऐप में पेस्ट कर दें।

## 2. अपने-आप रिमोट फ़ोल्डर बनाने के लिए फ़्री `Google OAuth Client ID` सेटअप
1. `https://console.cloud.google.com` पर एक मुफ़्त प्रोजेक्ट बनाएँ।
2. `Google Drive API` चालू करें।
3. `OAuth consent screen` में सीमित सुरक्षित स्कोप **`https://www.googleapis.com/auth/drive.file`** चुनें।
4. `Credentials` → `Create OAuth client ID` → **`Android`** (`Package name: ai.cinecod` + आपके `APK` साइनिंग की का `SHA-1`)।
5. प्राप्त `OAuth` टोकन (`GDRIVE_ACCESS_TOKEN`) से:
   `python3 cinecode_gdrive_pool/drive_pool_manager.py provision-slot slot_1`
   चलाने पर `root_folder` और सभी नेस्टेड `subfolders` बिना डुप्लिकेट बनाए अपने-आप तैयार हो जाएँगे।
