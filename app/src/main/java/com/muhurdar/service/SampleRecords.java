package com.muhurdar.service;

import static com.muhurdar.core.clock.ClockConfig.ISTANBUL_ZONE;

import com.muhurdar.core.clock.ApplicationClock;
import com.muhurdar.core.security.AuthenticatedUser;
import com.muhurdar.dto.AccessRequestRequest;
import com.muhurdar.dto.AccessRevocationRequest;
import com.muhurdar.dto.ApprovalStepResponse;
import com.muhurdar.dto.CancelRequest;
import com.muhurdar.dto.ChangeDetail;
import com.muhurdar.dto.DecisionRequest;
import com.muhurdar.dto.ResultRequest;
import com.muhurdar.dto.RiskRaiseRequest;
import com.muhurdar.dto.SystemChangeRequest;
import com.muhurdar.model.Decision;
import com.muhurdar.model.Outcome;
import com.muhurdar.model.Permission;
import com.muhurdar.model.RiskLevel;
import com.muhurdar.model.Role;
import com.muhurdar.model.RoleEntity;
import com.muhurdar.model.TargetSystem;
import com.muhurdar.model.User;
import com.muhurdar.model.UserPermission;
import com.muhurdar.repository.NotificationRepository;
import com.muhurdar.repository.UserPermissionRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The sample records of docs/14-seed-data.md. The fictional employees open and decide them with the
 * services that real users work with, only at moments of the last 60 days. So their approval steps,
 * revisions, audit events and notifications are what the application writes, and a record that
 * breaks a rule cannot be created.
 */
@Component
class SampleRecords {

  /** Whoever got a notification longer ago has read it. */
  private static final int UNREAD_DAYS = 3;

  private static final LocalTime PLANNED = LocalTime.of(9, 30);
  private static final LocalTime MORNING = LocalTime.of(9, 40);
  private static final LocalTime NOON = LocalTime.of(13, 15);
  private static final LocalTime AFTERNOON = LocalTime.of(16, 5);

  private final ChangeService changeService;
  private final AccessRequestService accessRequestService;
  private final ChangeSubmissionService submissionService;
  private final ChangeDecisionService decisionService;
  private final RiskRaiseService riskRaiseService;
  private final ChangeLifecycleService lifecycleService;
  private final AccessRevocationService revocationService;
  private final UserPermissionRepository userPermissionRepository;
  private final NotificationRepository notificationRepository;

  SampleRecords(
      ChangeService changeService,
      AccessRequestService accessRequestService,
      ChangeSubmissionService submissionService,
      ChangeDecisionService decisionService,
      RiskRaiseService riskRaiseService,
      ChangeLifecycleService lifecycleService,
      AccessRevocationService revocationService,
      UserPermissionRepository userPermissionRepository,
      NotificationRepository notificationRepository) {
    this.changeService = changeService;
    this.accessRequestService = accessRequestService;
    this.submissionService = submissionService;
    this.decisionService = decisionService;
    this.riskRaiseService = riskRaiseService;
    this.lifecycleService = lifecycleService;
    this.revocationService = revocationService;
    this.userPermissionRepository = userPermissionRepository;
    this.notificationRepository = notificationRepository;
  }

  /**
   * Plays all records, in the order in which they were opened.
   *
   * @param now the time of the base dataset; nothing happens after it
   */
  @Transactional(propagation = Propagation.MANDATORY)
  void create(
      Instant now,
      Map<String, User> users,
      Map<String, TargetSystem> systems,
      Map<String, Permission> permissions) {
    SecurityContext before = SecurityContextHolder.getContext();
    try {
      new Company(now, users, systems, permissions).play();
    } finally {
      SecurityContextHolder.setContext(before);
    }
    Instant unreadSince = now.minus(UNREAD_DAYS, ChronoUnit.DAYS);
    notificationRepository.findAll().stream()
        .filter(notification -> notification.getCreatedAt().isBefore(unreadSince))
        .forEach(
            notification ->
                notification.setReadAt(notification.getCreatedAt().plus(1, ChronoUnit.HOURS)));
  }

  /** The base dataset and its present day. */
  private final class Company {

    private final Instant now;
    private final LocalDate today;
    private final Map<String, User> users;
    private final Map<String, TargetSystem> systems;
    private final Map<String, Permission> permissions;

    Company(
        Instant now,
        Map<String, User> users,
        Map<String, TargetSystem> systems,
        Map<String, Permission> permissions) {
      this.now = now;
      this.today = LocalDate.ofInstant(now, ISTANBUL_ZONE);
      this.users = users;
      this.systems = systems;
      this.permissions = permissions;
    }

    void play() {
      customerSearch();
      expiredCertificate();
      warehouseAccess();
      reportArchive();
      leaveForm();
      invoiceTemplate();
      nightlyLoad();
      payrollAccess();
      absenceReport();
      campaignField();
      logRotation();
      warehouseIndex();
      contactImport();
      customerExport();
      warehousePartition();
      paymentTerms();
      reportAccess();
      exportDraft();
      titleList();
      phoneFormat();
      retentionDraft();
    }

    /** Closed as a success. */
    private void customerSearch() {
      Story story =
          system(
              58,
              "emp1",
              "CRM",
              new Plan(
                  "Müşteri aramasına vergi numarası filtresi",
                  "Destek ekibi müşterileri vergi numarasıyla da bulabilsin.",
                  "1. Arama ekranına alan ekle\n2. Dizini oluştur\n3. Yeni sürümü yayınla",
                  "Önceki sürüme dön ve dizini kaldır.",
                  List.of("Test ortamında denendi", "Destek ekibine haber verildi"),
                  RiskLevel.LOW,
                  54));
      story.submit(58).approve(57, "Uygundur.").approve(56, null);
      story.start(54).result(54, Outcome.SUCCESS, "Filtre yayında, arama süresi değişmedi.");
      story.close(53);
    }

    /** Closed after it had to be rolled back. */
    private void expiredCertificate() {
      Story story =
          system(
              52,
              "emp2",
              "PROD",
              new Plan(
                  "Üretim sunucularında TLS sertifikası yenileme",
                  "Sertifikaların süresi ay sonunda doluyor.",
                  "1. Sertifikaları kopyala\n2. Web sunucularını sırayla yeniden başlat",
                  "Eski sertifikaları geri yükle ve sunucuları yeniden başlat.",
                  List.of("Eski sertifikalar yedeklendi", "Bağımlı sistemler listelendi"),
                  RiskLevel.HIGH,
                  47));
      story.submit(52).approve(51, null).approve(50, "Nöbetçi ekip hazır olsun.").approve(49, null);
      story.start(47);
      story.result(
          47,
          Outcome.FAILED_ROLLED_BACK,
          "Ara sertifika eksikti, eski istemciler bağlanamadı. Eski sertifikalara dönüldü.");
      story.close(46);
    }

    /** The permission was granted at the last approval; its record is closed. */
    private void warehouseAccess() {
      Story story =
          access(
              44,
              "emp2",
              "DWH.QUERY",
              "Satış raporları için sorgu yetkisi",
              "Aylık satış raporunu veri ambarından hazırlayacağım.",
              85,
              RiskLevel.LOW);
      story.submit(44).approve(43, null).approve(42, "Yalnızca okuma yetkisidir.");
      UserPermission granted =
          userPermissionRepository.findAll().stream()
              .filter(held -> held.getGrantedByChange() != null)
              .findFirst()
              .orElseThrow();
      new Story(systems.get("DWH").getOwner().getUsername())
          .act(
              at(10, NOON),
              none ->
                  revocationService.revoke(
                      new AccessRevocationRequest(
                          granted.getId(), "Raporlar artık otomatik hazırlanıyor.")));
    }

    /** Cancelled while it waited for its second approval. */
    private void reportArchive() {
      Story story =
          system(
              40,
              "emp1",
              "DWH",
              new Plan(
                  "Eski raporların arşive taşınması",
                  "Beş yıldan eski raporlar ucuz depolamaya taşınacak.",
                  "1. Raporları listele\n2. Arşive kopyala\n3. Kaynaktan sil",
                  "Arşivden geri kopyala.",
                  List.of("Arşiv alanı ayrıldı"),
                  RiskLevel.MEDIUM,
                  30));
      story.submit(40).approve(39, null);
      story.cancel(38, "Raporlar denetim bitene kadar yerinde kalacak.");
    }

    /** Cancelled after all approvals; its requester is a manager, so the director approved. */
    private void leaveForm() {
      Story story =
          system(
              34,
              "mgr1",
              "HR",
              new Plan(
                  "İzin formuna vekil alanı eklenmesi",
                  "İzne çıkan kişinin yerine kimin baktığı formda görünsün.",
                  "1. Alanı ekle\n2. Bildirim şablonunu güncelle",
                  "Alanı gizle, şablonun önceki sürümünü geri yükle.",
                  List.of("İK ekibi metni onayladı"),
                  RiskLevel.MEDIUM,
                  26));
      story.submit(34).approve(33, null).approve(32, null);
      story.cancel(29, "Aynı alan yeni İK sürümünde hazır geliyor.");
    }

    /** Implemented; the owner of the system asked for it, so another owner approved. */
    private void invoiceTemplate() {
      Story story =
          system(
              27,
              "owner1",
              "ERP",
              new Plan(
                  "e-Fatura şablonunun güncellenmesi",
                  "Yeni şablon zorunlu alanları içeriyor.",
                  "1. Şablonu yükle\n2. Örnek fatura üret\n3. Varsayılan yap",
                  "Önceki şablonu yeniden varsayılan yap.",
                  List.of("Örnek fatura muhasebeyle kontrol edildi", "Önceki şablon saklandı"),
                  RiskLevel.HIGH,
                  21));
      story.submit(27).approve(26, null).approve(25, null).approve(24, "Yedek alındığını gördüm.");
      story.start(21).result(20, Outcome.SUCCESS, "İlk 200 fatura sorunsuz gönderildi.");
    }

    /** Implemented in part. */
    private void nightlyLoad() {
      Story story =
          system(
              24,
              "emp2",
              "DWH",
              new Plan(
                  "Gece yüklemesinin iki saat öne alınması",
                  "Sabah raporları mesai başlamadan hazır olsun.",
                  "1. Zamanlamayı değiştir\n2. Bağımlı işleri kaydır",
                  "Eski zamanlamayı geri yükle.",
                  List.of("Bağımlı işler listelendi"),
                  RiskLevel.MEDIUM,
                  18));
      story.submit(24).approve(23, null).approve(22, null);
      story.start(18);
      story.result(16, Outcome.PARTIAL, "Satış yüklemesi öne alındı, stok yüklemesi bekliyor.");
    }

    /**
     * Two requests that exclude each other are open at the same time (R8): the first one is
     * granted, so the last approval of the second one ends it without a permission.
     */
    private void payrollAccess() {
      Story edit =
          access(
              20,
              "emp2",
              "HR.PAYROLL_EDIT",
              "Bordro düzenleme yetkisi",
              "Bordro ekibindeki arkadaşımın iznini ben kapatıyorum.",
              29,
              RiskLevel.HIGH);
      edit.submit(20);
      Story approve =
          access(
              19,
              "emp2",
              "HR.PAYROLL_APPROVE",
              "Bordro onaylama yetkisi",
              "İzin döneminde bordroları da onaylamam istendi.",
              29,
              RiskLevel.HIGH);
      approve.submit(19);
      edit.approve(18, null).approve(17, null).approve(16, "Bir aylık süre uygundur.");
      approve.approve(15, null).approve(14, null).approve(13, null);
    }

    /** Approved, but the planned date has passed. */
    private void absenceReport() {
      Story story =
          system(
              17,
              "emp2",
              "HR",
              new Plan(
                  "Devamsızlık raporuna birim kırılımı",
                  "Birim yöneticileri kendi ekiplerini ayrı görmek istiyor.",
                  "1. Sorguyu değiştir\n2. Raporu yayınla",
                  "Raporun önceki sürümünü yayınla.",
                  List.of("Kişisel veriler maskelendi"),
                  RiskLevel.MEDIUM,
                  3));
      story.submit(17).approve(16, null).approve(14, null);
    }

    /** In progress; it was rejected first and approved as revision 2. */
    private void campaignField() {
      Plan plan =
          new Plan(
              "Müşteri kartına kampanya izni alanı",
              "Kampanya e-postaları yalnızca izin verenlere gitsin.",
              "1. Alanı ekle\n2. Mevcut izinleri aktar",
              "Alanı kaldır.",
              List.of("Alan adları belirlendi"),
              RiskLevel.LOW,
              4);
      Story story = system(15, "emp1", "CRM", plan);
      story.submit(15).approve(14, null);
      story.reject(13, "Aktarılan izinlerin nasıl geri alınacağı planda yok.");
      story.edit(
          12,
          "CRM",
          plan.withBackoutPlan("Aktarımdan önceki yedeği geri yükle, sonra alanı kaldır."));
      story.submit(12).approve(11, null).approve(10, "Şimdi tamam.");
      story.start(4);
    }

    /** In progress; a security user asked for it, so the other one approved. */
    private void logRotation() {
      Story story =
          system(
              12,
              "sec1",
              "PROD",
              new Plan(
                  "Erişim günlüklerinin merkezi sunucuya aktarılması",
                  "Günlükler sunucularda yalnızca 7 gün tutuluyor.",
                  "1. Aktarım aracını kur\n2. Sunucuları sırayla bağla\n3. Kayıpları kontrol et",
                  "Aracı durdur, yerel saklama ayarına dön.",
                  List.of("Disk alanı ayrıldı", "Aktarım test sunucusunda denendi"),
                  RiskLevel.HIGH,
                  2));
      story.submit(12).approve(11, null).approve(9, null).approve(8, null);
      story.start(2);
    }

    /** Approved and planned for next week. */
    private void warehouseIndex() {
      Story story =
          system(
              9,
              "emp1",
              "DWH",
              new Plan(
                  "Satış tablosuna tarih dizini",
                  "Aylık raporların sorgusu 40 saniye sürüyor.",
                  "1. Dizini çevrimiçi oluştur\n2. Sorgu planını kontrol et",
                  "Dizini sil.",
                  List.of("Boş disk alanı kontrol edildi"),
                  RiskLevel.MEDIUM,
                  -4));
      story.submit(9).approve(8, null).approve(6, "Yükleme saatleri dışında yapılsın.");
    }

    /** Approved and planned for next week; the requester is a manager. */
    private void contactImport() {
      Story story =
          system(
              8,
              "mgr2",
              "CRM",
              new Plan(
                  "Fuar kişi listesinin içe aktarılması",
                  "Fuarda toplanan 350 kişi müşteri adayı olarak eklenecek.",
                  "1. Listeyi temizle\n2. İçe aktar\n3. Yinelenenleri birleştir",
                  "İçe aktarma etiketine sahip kayıtları sil.",
                  List.of("İzin formları saklandı"),
                  RiskLevel.LOW,
                  -6));
      story.submit(8).approve(7, null).approve(5, null);
    }

    /** Waits for its first approval as revision 2, after the first one was rejected. */
    private void customerExport() {
      Story story =
          access(
              7,
              "emp1",
              "CRM.EXPORT",
              "Müşteri listesini dışa aktarma yetkisi",
              "Memnuniyet anketi için müşteri listesi gerekiyor.",
              80,
              RiskLevel.MEDIUM);
      story.submit(7).reject(6, "Tek bir anket için 80 gün çok uzun.");
      story.edit(
          2,
          "CRM.EXPORT",
          "Müşteri listesini dışa aktarma yetkisi",
          "Memnuniyet anketi için müşteri listesi gerekiyor. Anket iki hafta sürüyor.",
          14,
          RiskLevel.MEDIUM);
      story.submit(2);
    }

    /** Waits for security: an approver has raised the risk. */
    private void warehousePartition() {
      Story story =
          system(
              6,
              "emp2",
              "DWH",
              new Plan(
                  "Hareket tablosunun aylara bölünmesi",
                  "Tablo 200 milyon satırı geçti, bakım işleri uzuyor.",
                  "1. Bölümlü tabloyu oluştur\n2. Veriyi taşı\n3. Tablo adlarını değiştir",
                  "Eski tablonun adını geri ver; tablo bir ay saklanacak.",
                  List.of("Taşıma süresi ölçüldü", "Yedek alındı"),
                  RiskLevel.MEDIUM,
                  -8));
      story.submit(6);
      story.raiseRisk(5, RiskLevel.HIGH, "Bütün raporlar bu tabloyu kullanıyor.");
      story.approve(5, null).approve(4, null);
    }

    /** Waits for its first approval. */
    private void paymentTerms() {
      system(
              3,
              "emp1",
              "ERP",
              new Plan(
                  "Ödeme vadesi seçeneklerine 45 gün eklenmesi",
                  "İki tedarikçiyle yeni sözleşme 45 gün vadeli.",
                  "1. Vade kodunu tanımla\n2. Tedarikçi kartlarını güncelle",
                  "Vade kodunu pasife al, kartları eski vadeye döndür.",
                  List.of("Sözleşmeler muhasebeye iletildi"),
                  RiskLevel.HIGH,
                  -5))
          .submit(3);
    }

    /** Waits for the owner of the system. */
    private void reportAccess() {
      access(
              3,
              "emp2",
              "ERP.REPORT_VIEW",
              "Muhasebe raporlarını görüntüleme yetkisi",
              "Bütçe toplantısı için gider raporlarına bakmam gerekiyor.",
              30,
              RiskLevel.LOW)
          .submit(3)
          .approve(2, null);
    }

    /** A draft of an access request. */
    private void exportDraft() {
      access(
          3,
          "emp2",
          "DWH.EXPORT",
          "Veri ambarından dışa aktarma yetkisi",
          "Tahmin modelini yerelde denemek istiyorum.",
          20,
          RiskLevel.MEDIUM);
    }

    /** A draft without a backout plan: it cannot be submitted like this (R5). */
    private void titleList() {
      system(
          2,
          "emp1",
          "HR",
          new Plan(
              "Unvan listesinin sadeleştirilmesi",
              "Aynı anlama gelen 14 unvan birleştirilecek.",
              "1. Eşleştirme tablosunu yükle\n2. Personel kartlarını güncelle",
              null,
              List.of("İK ekibi eşleştirmeyi onayladı"),
              RiskLevel.MEDIUM,
              -10));
    }

    /** Waits for the owner; a delegate gave the first approval today. */
    private void phoneFormat() {
      Story story =
          system(
              1,
              "emp1",
              "CRM",
              new Plan(
                  "Telefon numaralarının tek biçime getirilmesi",
                  "Numaralar uluslararası biçimde saklanacak.",
                  "1. Dönüşümü test et\n2. Toplu güncellemeyi çalıştır",
                  "Güncellemeden önce saklanan eski numaraları geri yaz.",
                  List.of("Eski numaralar ayrı sütunda saklanıyor"),
                  RiskLevel.LOW,
                  -3));
      story.submit(1);
      // The delegation from mgr1 to mgr2 begins with the dataset.
      story.approveAs("mgr2", now, "Burak Bey adına onayladım.");
    }

    /** A complete draft. */
    private void retentionDraft() {
      system(
          1,
          "emp1",
          "DWH",
          new Plan(
              "Ham veri saklama süresinin 90 güne indirilmesi",
              "Ham dosyalar 180 gün tutuluyor, 90 gün yeterli.",
              "1. Saklama kuralını değiştir\n2. Temizliği başlat",
              "Kuralı eski değerine getir; silinen dosyaları yedekten yükle.",
              List.of("Yedeklerin okunabildiği denendi"),
              RiskLevel.MEDIUM,
              -12));
    }

    /**
     * @param daysAgo at least 1, so that no time of that day is still to come
     */
    private Instant at(int daysAgo, LocalTime time) {
      return today.minusDays(daysAgo).atTime(time).atZone(ISTANBUL_ZONE).toInstant();
    }

    private Story system(int daysAgo, String requester, String system, Plan plan) {
      return new Story(requester)
          .act(
              at(daysAgo, MORNING),
              none -> changeService.createSystemChange(request(system, plan, null)));
    }

    private SystemChangeRequest request(String system, Plan plan, Long version) {
      OffsetDateTime planned =
          today
              .minusDays(plan.plannedDaysAgo())
              .atTime(PLANNED)
              .atZone(ISTANBUL_ZONE)
              .toOffsetDateTime();
      return new SystemChangeRequest(
          plan.title(),
          plan.description(),
          systems.get(system).getId(),
          plan.steps(),
          plan.backoutPlan(),
          plan.checklist(),
          planned,
          plan.riskLevel(),
          version);
    }

    /**
     * @param days how long the permission is wanted, counted from the request
     */
    private Story access(
        int daysAgo,
        String requester,
        String permission,
        String title,
        String reason,
        int days,
        RiskLevel riskLevel) {
      return new Story(requester)
          .act(
              at(daysAgo, MORNING),
              none ->
                  accessRequestService.create(
                      request(
                          requester,
                          permission,
                          title,
                          reason,
                          today.minusDays(daysAgo).plusDays(days),
                          riskLevel,
                          null)));
    }

    private AccessRequestRequest request(
        String target,
        String permission,
        String title,
        String reason,
        LocalDate validUntil,
        RiskLevel riskLevel,
        Long version) {
      return new AccessRequestRequest(
          title,
          users.get(target).getId(),
          permissions.get(permission).getId(),
          validUntil,
          riskLevel,
          reason,
          version);
    }

    /** One record and what happens to it; every action says how many days ago it was. */
    private final class Story {

      private final String requester;
      private ChangeDetail record;

      Story(String requester) {
        this.requester = requester;
      }

      Story submit(int daysAgo) {
        return act(at(daysAgo, NOON), was -> submissionService.submit(was.id(), was.version()));
      }

      /** Whoever has the present step decides. */
      Story approve(int daysAgo, String comment) {
        return approveAs(presentApprover(), at(daysAgo, AFTERNOON), comment);
      }

      Story approveAs(String username, Instant moment, String comment) {
        return as(
            username,
            moment,
            was -> decisionService.approve(was.id(), new DecisionRequest(was.version(), comment)));
      }

      Story reject(int daysAgo, String comment) {
        return as(
            presentApprover(),
            at(daysAgo, AFTERNOON),
            was -> decisionService.reject(was.id(), new DecisionRequest(was.version(), comment)));
      }

      Story raiseRisk(int daysAgo, RiskLevel riskLevel, String comment) {
        return as(
            presentApprover(),
            at(daysAgo, NOON),
            was ->
                riskRaiseService.raise(
                    was.id(), new RiskRaiseRequest(was.version(), riskLevel, comment)));
      }

      Story edit(int daysAgo, String system, Plan plan) {
        return act(
            at(daysAgo, MORNING),
            was ->
                changeService.updateSystemChange(was.id(), request(system, plan, was.version())));
      }

      Story edit(
          int daysAgo,
          String permission,
          String title,
          String reason,
          int days,
          RiskLevel riskLevel) {
        LocalDate validUntil = today.minusDays(daysAgo).plusDays(days);
        return act(
            at(daysAgo, MORNING),
            was ->
                accessRequestService.update(
                    was.id(),
                    request(
                        requester,
                        permission,
                        title,
                        reason,
                        validUntil,
                        riskLevel,
                        was.version())));
      }

      Story start(int daysAgo) {
        return act(at(daysAgo, MORNING), was -> lifecycleService.start(was.id(), was.version()));
      }

      Story result(int daysAgo, Outcome outcome, String note) {
        return act(
            at(daysAgo, AFTERNOON),
            was ->
                lifecycleService.recordResult(
                    was.id(), new ResultRequest(was.version(), outcome, note)));
      }

      Story close(int daysAgo) {
        return act(at(daysAgo, MORNING), was -> lifecycleService.close(was.id(), was.version()));
      }

      Story cancel(int daysAgo, String reason) {
        return act(
            at(daysAgo, NOON),
            was -> lifecycleService.cancel(was.id(), new CancelRequest(was.version(), reason)));
      }

      private String presentApprover() {
        return record.approvalSteps().stream()
            .filter(step -> step.decision() == Decision.PENDING)
            .map(ApprovalStepResponse::approver)
            .findFirst()
            .orElseThrow()
            .username();
      }

      /** An action of the requester. */
      Story act(Instant moment, UnaryOperator<ChangeDetail> action) {
        return as(requester, moment, action);
      }

      private Story as(String username, Instant moment, UnaryOperator<ChangeDetail> action) {
        signIn(users.get(username));
        ApplicationClock.runAt(moment, () -> record = action.apply(record));
        return this;
      }
    }
  }

  private static void signIn(User user) {
    Set<Role> roles = user.getRoles().stream().map(RoleEntity::getName).collect(Collectors.toSet());
    AuthenticatedUser principal = new AuthenticatedUser(user.getId(), user.getUsername(), roles);
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        UsernamePasswordAuthenticationToken.authenticated(
            principal, null, AuthenticatedUser.authoritiesOf(roles)));
    SecurityContextHolder.setContext(context);
  }

  /**
   * The content of a system change.
   *
   * @param plannedDaysAgo negative for a day to come
   */
  private record Plan(
      String title,
      String description,
      String steps,
      String backoutPlan,
      List<String> checklist,
      RiskLevel riskLevel,
      int plannedDaysAgo) {

    Plan withBackoutPlan(String other) {
      return new Plan(title, description, steps, other, checklist, riskLevel, plannedDaysAgo);
    }
  }
}
