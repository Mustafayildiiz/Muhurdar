# Mühürdar

[![CI](https://github.com/Mustafayildiiz/Muhurdar/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Mustafayildiiz/Muhurdar/actions/workflows/ci.yml)

Yapay Zekâ Destekli Değişiklik ve Yetki Yönetimi Test Sistemi.

Sistem değişiklikleri ve yetki talepleri açılır, sıralı onaydan geçer, uygulanır ve denetim kaydıyla kapatılır. Bir AI test ajanı, onay ve görevler ayrılığı kurallarını dolanmaya çalışır.

**Pipeline:** Push → Build → Unit → Integration (+JaCoCo) → E2E → Agent normal → Agent faultlab → Deploy (Render + Neon) → Health check

**Yığın:** Java 25 · Spring Boot 4 · Thymeleaf · PostgreSQL · Docker · GitHub Actions · Gemini

**Belgeler:** [`docs/`](docs/) · Ajan kuralları: [`AGENTS.md`](AGENTS.md)

> Proje genel değişiklik yönetimi (ITIL) mantığıyla kurulur. Hiçbir şirkete ait ekran, form metni veya gerçek veri içermez.

## Lisans
Tüm hakları saklıdır. Ayrıntı: [LICENSE](LICENSE).
