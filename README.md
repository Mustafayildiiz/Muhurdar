# Mühürdar

[![CI](https://github.com/Mustafayildiiz/Muhurdar/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Mustafayildiiz/Muhurdar/actions/workflows/ci.yml)

Yapay Zekâ Destekli Değişiklik ve Yetki Yönetimi Test Sistemi.

Sistem değişiklikleri ve yetki talepleri açılır, sıralı onaydan geçer, uygulanır ve denetim kaydıyla kapatılır. Bir AI test ajanı, onay ve görevler ayrılığı kurallarını dolanmaya çalışır.

**Pipeline:** Push → Build → Unit → Integration (+JaCoCo) → E2E → Agent normal → Agent faultlab → Deploy (Render + Neon) → Health check

**Yığın:** Java 25 · Spring Boot 4 · Thymeleaf · PostgreSQL · Docker · GitHub Actions · Gemini

**Belgeler:** [`docs/`](docs/) · Ajan kuralları: [`AGENTS.md`](AGENTS.md)

> Proje genel değişiklik yönetimi (ITIL) mantığıyla kurulur. Hiçbir şirkete ait ekran, form metni veya gerçek veri içermez.

## Canlıya alma
`main`'deki her başarılı hat, uygulama imajını `ghcr.io/mustafayildiiz/muhurdar:<commit SHA>` adresine gönderir ve Render'a deploy eder. Aşağıdaki kurulum yapılana kadar imaj yine gönderilir, deploy adımı uyarı vererek atlanır.

Bir kez yapılacaklar:

1. **Neon:** Bir PostgreSQL 17 veritabanı oluşturun. Bağlantı adresinde "Connection pooling" kapalı olsun; Flyway doğrudan bağlantı ister.
2. **İmaj erişimi:** İlk `main` hattından sonra GitHub'da `muhurdar` paketi oluşur ve gizlidir. Ya paketi herkese açık yapın ya da yalnızca `read:packages` yetkili bir "personal access token (classic)" oluşturup Render'da "Registry Credential" olarak ekleyin.
3. **Render:** "Web Service" → "Existing Image" ile `ghcr.io/mustafayildiiz/muhurdar:<commit SHA>` imajından bir servis oluşturun. "Health Check Path" değeri `/actuator/health` olsun.
4. **Render ortam değişkenleri:**

   | Ad | Değer |
   |---|---|
   | `SPRING_PROFILES_ACTIVE` | `prod,demo` |
   | `SPRING_DATASOURCE_URL` | `jdbc:postgresql://<neon-sunucusu>/<veritabanı>?sslmode=require` |
   | `SPRING_DATASOURCE_USERNAME` | Neon kullanıcısı |
   | `SPRING_DATASOURCE_PASSWORD` | Neon parolası |
   | `DEMO_PASSWORD` | Demo hesaplarının parolası |
   | `GEMINI_API_KEY` | İsteğe bağlı; geri dönüş planı önerilerini açar. Ayarlanırsa kullanıcıların yazdığı adımlar ve geri dönüş planları Google Gemini'ye gönderilir; ücretsiz katmanda Google bunları ürünlerini geliştirmek için kullanabilir. |

5. **GitHub → Settings → Secrets and variables → Actions:** Render'daki "Deploy Hook" adresini `RENDER_DEPLOY_HOOK` adlı *secret*, uygulamanın adresini (`https://….onrender.com`) `APP_URL` adlı *variable* olarak ekleyin. İsteğe bağlı `GEMINI_API_KEY` adlı *secret*, AI test ajanının CI'da yeni saldırılar planlamasını sağlar; yoksa yalnızca kayıtlı saldırılar çalışır. Ajan sırayla üç ücretsiz modeli dener; başka modeller için adlarını virgülle ayırarak `GEMINI_MODEL` adlı *variable* olarak ekleyin. Aynı anahtarla eksik testler için öneri de yazılır. Ajan Google'a yalnızca bu depodaki belgeleri, API tanımını, uydurma test verisini, testlerin adlarını ve test edilmemiş metotların listesini gönderir.
6. **Gece sıfırlaması:** Aynı yere iki *secret* daha ekleyin:

   | Ad | Değer |
   |---|---|
   | `NEON_DATABASE_URL` | Neon'un verdiği bağlantı adresi: `postgresql://<kullanıcı>:<parola>@<neon-sunucusu>/<veritabanı>?sslmode=require` ("Connection pooling" kapalı) |
   | `DEMO_PASSWORD` | Render'daki `DEMO_PASSWORD` ile **aynı** parola; farklıysa ilk geceden sonra giriş sayfasındaki demo hesapları açılmaz |

   Ardından Actions → "Demo reset" → "Run workflow" ile bir kez elle çalıştırın.

Ücretsiz Render servisi 15 dakika istek almazsa uyur. Aynı işlemci ve bellek sınırıyla yapılan yerel denemede uygulama yaklaşık 4,5 dakikada açıldı; uyandıktan sonraki ilk istek bu kadar bekleyebilir.

### Demo verisi
`dev` ve `demo` profilleri boş bir veritabanını kullanıcılar, sistemler ve son 60 güne yayılmış 23 örnek kayıtla doldurur. "Demo reset" hattı her gece 03:00'te (İstanbul) ziyaretçilerin bütün değişikliklerini siler ve veriyi yeniden yükler; bunu o an canlıda olan imajla yapar. Secret'lar yoksa uyarı verip hiçbir şey yapmaz. GitHub, 60 gün boyunca değişiklik olmayan herkese açık depolarda zamanlanmış hatları kapatır; Actions sayfasından yeniden açılabilir.

Dolu bir veritabanına örnek kayıt eklenmez. Yerelde örnek kayıtları görmek için uygulamayı bir kez `--muhurdar.seed.reset=true` ile çalıştırın; bu, veritabanındaki **bütün verileri siler**.

Parolaları, Neon adresini ve deploy hook adresini depoya yazmayın. Hook adresini bilen herkes deploy başlatabilir.

## Lisans
Tüm hakları saklıdır. Ayrıntı: [LICENSE](LICENSE).
