# 30daysScaleGuard — Tasarım

**Tarih:** 2026-08-07
**Durum:** Onaylandı (kullanıcı onayı alındı), spec inceleme bekleniyor

## Mimari Güncelleme (2026-08-08)

Firebase Cloud Functions (2. nesil) kullanmak için Blaze plana yükseltme gerekiyor, ve
Türkiye'deki Google Cloud faturalama hesapları için zorunlu, iadeli 1500 TL ön ödeme
isteniyor. Kullanıcı bunu ödemek istemedi. Bu nedenle **Cloud Functions kaldırıldı**;
`functions/` altındaki TypeScript mantığı (kilit/ceza kararları) artık **Android
uygulamasının içinde, Kotlin'e taşınarak** çalışıyor:

- `applyYemeksepetiPenalty` → Android'de `com.scaleguard.app.lock.PenaltyLogic`, doğrudan
  `YemeksepetiNotificationListenerService` içinden çağrılıyor (Firestore trigger'ı yok,
  sipariş tespit edilir edilmez ceza anında client-side uygulanıyor)
- `checkAndLockIfMissing` (akşam kilit kontrolü) ve `clearLockOnWeightLog` (kilo girince
  kilit açma) henüz Android'e taşınmadı — bunlar Wear OS planına bağlı, o plan sırasında
  taşınacak
- Firestore hâlâ tek veri deposu olarak kullanılıyor (Spark/ücretsiz plan yeterli),
  `functions/` klasörü kod referansı olarak repoda kalıyor ama deploy edilmeyecek
- `firestore.rules` değişmedi (`allow read, write: if request.auth != null`)

## Amaç

Kullanıcı (Samsung S23 + Galaxy Watch 7 sahibi) 30 gün boyunca kilo vermek istiyor ve
kendini denetleyecek bir dış otorite yok. Bu proje, akşamları zorunlu kilo girişini ve
Yemeksepeti üzerinden yemek siparişi verilmesini otomatik olarak tespit edip, saat
üzerinde kullanıcının kendi başına kaldıramayacağı bir "kilit" ile cezalandıran, ve
tüm süreci (kilo, aktivite, ihlaller, tahlil sonuçları, diyet planı) tek bir web
dashboard'unda gösteren bir sistem kurar.

## Kapsam

**Dahil:**
- Wear OS uygulaması (Galaxy Watch 7): kilo girişi + yumuşak kilit ekranı
- Android uygulaması (Samsung S23): Notification Listener (Yemeksepeti tespiti),
  Health Connect senkronizasyonu, Firestore ↔ Wear OS köprüsü
- Firebase backend: Firestore + Cloud Functions (zamanlanmış kilit tetikleyici, ceza
  mantığı, streak takibi)
- Web Dashboard (Firebase Hosting): kilo trendi, aktivite, ihlal/streak geçmişi,
  30 günlük diyet planı, Hunger Buster kullanım log'u, sağlık/tahlil risk paneli

**Kapsam dışı (kullanıcı tercihiyle):**
- Gmail entegrasyonu (Notification Listener yeterli görüldü)
- Telefon tarafında uygulama engelleme / app blocker
- Sert kiosk-lock (Device Owner / screen pinning) — yumuşak kilit tercih edildi
- Play Store yayını — cihaza sideload/debug build olarak kurulacak

## Mimari

```
┌─────────────────┐     Data Layer API      ┌──────────────────┐
│  Galaxy Watch 7  │◄───────(BT/WiFi)───────►│   Samsung S23     │
│  (Wear OS app)   │   lock/unlock, kilo      │  (Android app)    │
│                  │                          │                   │
│ - Kilo giriş UI  │                          │ - NotificationListener│
│ - Kilit overlay  │                          │   (Yemeksepeti tespiti)│
└──────────────────┘                          │ - Health Connect sync │
                                               └────────┬──────────┘
                                                        │ HTTPS (outbound)
                                                        ▼
                                          ┌─────────────────────────┐
                                          │        Firebase          │
                                          │  - Firestore (veri)      │
                                          │  - Cloud Functions       │
                                          │    (zamanlanmış kilit,   │
                                          │     ceza mantığı)        │
                                          │  - Auth                 │
                                          │  - Hosting (Dashboard)  │
                                          └───────────┬─────────────┘
                                                       │
                                                       ▼
                                          ┌─────────────────────────┐
                                          │   Control Plane          │
                                          │   Dashboard (web)        │
                                          └─────────────────────────┘
```

Hem telefon hem saat sadece Firebase'e *çıkış* (outbound) bağlantısı kurar; bu yüzden
değişen IP/ağ sorun teşkil etmez.

## Bileşenler

### 1. Wear OS App (Kotlin)
- **Kilo giriş ekranı:** Sayı seçici (bezel destekli), gün başına bir kayıt
- **Kilit modu:** `locked=true` mesajı gelince tam ekran, arka plana atılsa da foreground
  service ile öne dönen bir Activity açılır; kilo girilince otomatik kapanır
- Wear OS Data Layer API (`MessageClient`) ile telefonla haberleşir

### 2. Android App (Kotlin)
- **NotificationListenerService:** `com.yemeksepeti.android` paketinden gelen
  bildirimleri filtreler (örn. "siparişiniz alındı"), eşleşirse Firestore'a olay yazar
- **Health Connect okuma:** adım/egzersiz/kalori verisini periyodik (örn. günde birkaç
  kez) Firestore'a yazar
- **Köprü servisi:** Firestore'daki `locked` alanını dinler, değişiklikte Wear OS'a
  Data Layer üzerinden kilit/kilit-aç komutu iletir

### 3. Firebase Backend
- **Firestore koleksiyonları:**
  - `dailyLogs/{date}`: kilo, Hunger Buster alındı mı, granola öğünü işaretli mi
  - `activity/{date}`: adım, egzersiz süresi, kalori (Health Connect'ten)
  - `violations/{id}`: tarih, tip (kilo girilmedi / Yemeksepeti siparişi), streak etkisi
  - `state/current`: `locked` boolean, `streak` sayacı
- **Cloud Functions:**
  - `checkEveningDeadline` (scheduled, örn. 21:00 + tolerans): o günün `dailyLogs`
    kaydı yoksa `state.locked = true`
  - `onYemeksepetiEvent` (Firestore trigger): `violations`'a kayıt düşer, `streak`
    sıfırlanır, `state.locked = true`
  - `onWeightLogged` (Firestore trigger): `state.locked = false`

### 4. Dashboard (Firebase Hosting, Firebase Auth ile korumalı)
- Kilo trend grafiği (30 günlük)
- Aktivite özeti (adım/egzersiz)
- İhlal/streak geçmişi
- 30 günlük diyet planı (statik içerik, aşağıda)
- Hunger Buster kullanım log'u (günlük evet/hayır + kilo ile korelasyon)
- **Risk Paneli:** Trigliserid (275, referans 0-150), HDL (31, referans 40-80),
  Ürik asit (9.2, referans 3.4-7) gibi kritik değerler referans aralıklarıyla
  gösterilir; gün 30'da "tahlilleri tekrarlat" hatırlatıcısı

## Veri Akışı — Örnek Senaryo (Akşam Kilidi)

1. 21:00'de `checkEveningDeadline` çalışır, bugünün `dailyLogs` kaydı yok
2. `state.locked = true` yazılır
3. Telefon uygulaması bu değişikliği dinler, Wear OS'a `LOCK` mesajı gönderir
4. Saat tam ekran kilo giriş ekranını açar, kapatılamaz hale getirir
5. Kullanıcı kilo girer → saat, telefon üzerinden Firestore'a `dailyLogs/{date}` yazar
6. `onWeightLogged` tetiklenir, `state.locked = false`
7. Telefon bunu dinler, Wear OS'a `UNLOCK` mesajı gönderir, kilit ekranı kapanır

## Hata Durumları / Kenar Durumlar

- **Telefon-saat Bluetooth bağlantısı kopuksa:** Wear OS app kendi başına internete
  çıkamıyorsa kilit komutu gecikir; saat son bilinen durumda kalır, bağlantı
  kurulduğunda senkronize olur
- **Health Connect izni verilmemişse:** Aktivite verisi boş kalır, dashboard'da
  "veri yok" gösterilir, sistemin geri kalanı etkilenmez
- **Yanlış pozitif Yemeksepeti bildirimi** (örn. promosyon bildirimi, sipariş değil):
  Metin eşleşmesi sadece sipariş onay ifadelerine ("siparişiniz alındı/yolda") göre
  yapılır; kullanıcı dashboard'dan ihlali manuel olarak iptal edebilir (yanlış pozitif
  düzeltme mekanizması)

## Test Stratejisi

- Wear OS kilit ekranı: manuel cihaz testi (emülatörde Data Layer sınırlı çalışır)
- Notification Listener: test bildirimleri ile paket adı + metin eşleşmesi doğrulanır
- Cloud Functions: Firebase emulator suite ile zamanlanmış fonksiyon ve trigger'lar
  yerel test edilir
- Dashboard: Firestore emulator verisiyle manuel gözden geçirme

## Sonraki Adım

Bu spec onaylandıktan sonra `writing-plans` skill'i ile adım adım implementasyon
planına geçilecek.
