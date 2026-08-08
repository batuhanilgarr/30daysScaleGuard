# ScaleGuard Dashboard

Vanilla HTML/CSS/JS, Firebase Hosting'e statik olarak deploy edilir. Build adımı yok.

## Kurulum (tek seferlik)

1. **Web app kaydı:** Firebase Console → Project Settings → General → "Your apps" →
   Web app ekle. Alacağın `firebaseConfig` değerlerini
   `dashboard/public/js/firebase-config.js` içine yapıştır (şu an `REPLACE_ME`
   placeholder'ları var). Bu değerler gizli değildir, commit edilebilir —
   güvenlik Firestore Rules + Auth ile sağlanıyor.
2. **Giriş kullanıcısı:** Firebase Console → Authentication → Users → kendi
   e-posta/şifreni ekle (Email/Password sağlayıcısını etkinleştirmen gerekebilir).
3. **(Opsiyonel) Firebase CLI:** `npm i -g firebase-tools`, `firebase login`.

## Yerel geliştirme

```
cd dashboard/public && python3 -m http.server 8080
```

`firebase-config.js` doldurulmadan Auth/Firestore çağrıları başarısız olur; sayfa
iskeleti (layout, boş durumlar) yine de görüntülenir.

## Deploy

```
firebase deploy --only hosting
```

(Proje kökünden, `firebase.json`'daki `hosting.public: "dashboard/public"` ayarını kullanır.)

## Diyet planı

`dashboard/public/data/diet-plan.json` şu an boş (`{"days": []}`). Doldururken şu
şekli kullan:

```json
{
  "days": [
    { "day": 1, "meals": ["Kahvaltı: ...", "Öğle: ...", "Akşam: ..."] },
    { "day": 2, "meals": ["..."] }
  ]
}
```

Dosya deploy gerektirmeden düzenlenebilir; dashboard her sayfa yüklemesinde
`fetch` ile okur.

## Yeni Firestore koleksiyonu: `labResults`

Risk paneli için eklendi (spec'te yoktu, dashboard'dan manuel girilir):

```
labResults/{autoId}: { trigliserid: number, hdl: number, uricAcid: number, createdAt: epoch millis }
```

Referans aralıkları `js/app.js` içinde `LAB_REFERENCE` sabitinde tanımlı
(Trigliserid 0–150, HDL 40–80, Ürik asit 3.4–7 mg/dL — spec'teki değerler).
`firestore.rules` zaten `if request.auth != null` ile tüm koleksiyonları
kapsadığı için ek bir rule değişikliği gerekmedi.
