package org.sync_astra.backendjava;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.sync_astra.backendjava.dtos.request.PublicSosDispatchRequestDTO;
import org.sync_astra.backendjava.dtos.request.ScanAlertPart2RequestDTO;
import org.sync_astra.backendjava.dtos.request.ScanAlertRequestDTO;
import org.sync_astra.backendjava.dtos.response.GuardianAlertDTO;
import org.sync_astra.backendjava.dtos.response.PublicAssistanceDTO;
import org.sync_astra.backendjava.dtos.response.PublicSosDispatchResponseDTO;
import org.sync_astra.backendjava.mapper.mapperImpl.BadgeMapper;
import org.sync_astra.backendjava.mapper.mapperImpl.ScanAlertMapper;
import org.sync_astra.backendjava.model.Badge;
import org.sync_astra.backendjava.model.Categories.AlertStatus;
import org.sync_astra.backendjava.model.Categories.RelationShip;
import org.sync_astra.backendjava.model.Guardians;
import org.sync_astra.backendjava.model.ScanAlert;
import org.sync_astra.backendjava.model.Users;
import org.sync_astra.backendjava.repository.ScanAlertRepository;
import org.sync_astra.backendjava.repository.UserRepository;
import org.sync_astra.backendjava.service.ScanAlertService;
import org.sync_astra.backendjava.service.apiCloud.DniService;
import org.sync_astra.backendjava.service.cloudinary.ImageStorageService;
import org.sync_astra.backendjava.service.email.EmailOrchestratorService;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AlertSosAndEscalationTest {

    @Mock private ScanAlertRepository scanAlertRepository;
    @Mock private EmailOrchestratorService emailOrchestratorService;
    @Mock private ScanAlertMapper scanAlertMapper;
    @Mock private ImageStorageService imageStorageService;
    @Mock private BadgeMapper badgeMapper;
    @Mock private DniService dniService;
    @Mock private UserRepository userRepository;

    private ScanAlertService scanAlertService;
    private Users owner;
    private Badge badge;
    private Guardians primary;
    private Guardians aux1;

    @BeforeEach
    void setUp() {
        scanAlertService = new ScanAlertService(
                scanAlertRepository,
                emailOrchestratorService,
                scanAlertMapper,
                imageStorageService,
                badgeMapper,
                dniService,
                userRepository
        );

        owner = Users.builder().id(1L).uuid(UUID.randomUUID()).dni("12345678").email("owner@example.com").build();
        primary = Guardians.builder()
                .id(1L).uuid(UUID.randomUUID()).name("Ana Torres").email("ana@example.com").phone("987654321")
                .relationship(RelationShip.MADRE).legalRepresentative(true).build();
        aux1 = Guardians.builder()
                .id(2L).uuid(UUID.randomUUID()).name("Carlos Perez").email("carlos@example.com").phone("912345678")
                .relationship(RelationShip.TIO).legalRepresentative(false).build();

        badge = Badge.builder()
                .id(10L).uuid(UUID.randomUUID()).dni("87654321").fullName("Lucia Torres Mendoza")
                .userRegister(owner)
                .guardians(List.of(primary, aux1))
                .build();
    }

    @Test
    void processAndSendAlert_notifiesOnlyPrimaryGuardianAndSets120sExpiry() throws Exception {
        ScanAlertRequestDTO request = ScanAlertRequestDTO.builder()
                .latitude(-12.0464).longitude(-77.0428).nameDevice("Chrome").ipAddress("127.0.0.1")
                .faceVector(new float[128]).build();
        MockMultipartFile file = new MockMultipartFile("file", "capture.jpg", "image/jpeg", new byte[]{1, 2});

        when(imageStorageService.uploadImage(any(), eq("reports"))).thenReturn("https://cdn.example.com/rep.jpg");
        when(scanAlertMapper.toModel(any())).thenReturn(new ScanAlert());
        when(scanAlertRepository.save(any(ScanAlert.class))).thenAnswer(inv -> {
            ScanAlert a = inv.getArgument(0);
            a.setId(100L);
            if (a.getUuid() == null) a.setUuid(UUID.randomUUID());
            return a;
        });

        UUID alertUuid = scanAlertService.processAndSendAlert(badge, file, request);

        assertNotNull(alertUuid);
        verify(emailOrchestratorService, times(1)).sendManageEmail(
                eq("GUARDIANS"), eq(primary.getUuid()), eq("ana@example.com"), anyString(),
                argThat(html -> html.contains("notificaciones?alert=") && !html.contains("tu-dominio.com")),
                eq("PRIMARY_GUARDIAN")
        );
        verify(emailOrchestratorService, never()).sendManageEmail(
                anyString(), any(), eq("carlos@example.com"), anyString(), anyString(), anyString()
        );
    }

    @Test
    void part2AndPublicStatus_hidePhoneNumbersAndExposesOnlyFirstNameUntilEscalated() {
        UUID alertUuid = UUID.randomUUID();
        ScanAlert activeAlert = ScanAlert.builder()
                .id(55L).uuid(alertUuid).badge(badge).status(AlertStatus.ACTIVE)
                .scannedAt(LocalDateTime.now()).expiresAt(Instant.now().plusSeconds(110))
                .latitude(-12.0).longitude(-77.0).build();

        when(scanAlertRepository.findByUuid(alertUuid)).thenReturn(Optional.of(activeAlert));
        when(scanAlertRepository.save(any(ScanAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        PublicAssistanceDTO dto = scanAlertService.processAndSendAlertPart2(alertUuid, new ScanAlertPart2RequestDTO());

        assertEquals("Lucia", dto.getFirstName());
        assertEquals("ACTIVE", dto.getAlertStatus());
        assertNotNull(dto.getPrimaryContact());
        assertEquals("Apoderado Titular", dto.getPrimaryContact().getLabel());
        assertEquals("tel:987654321", dto.getPrimaryContact().getTelUri());
        assertTrue(dto.getAuxiliaryContacts().isEmpty());
        assertNull(dto.getEmergencyLineUri());

        activeAlert.setStatus(AlertStatus.ESCALATED);
        activeAlert.setEscalatedAt(Instant.now());
        PublicAssistanceDTO escalated = scanAlertService.getPublicAlertStatus(alertUuid);

        assertEquals(1, escalated.getAuxiliaryContacts().size());
        assertEquals("Apoderado Auxiliar 1", escalated.getAuxiliaryContacts().get(0).getLabel());
        assertEquals("tel:912345678", escalated.getAuxiliaryContacts().get(0).getTelUri());
        assertEquals("tel:114", escalated.getEmergencyLineUri());
    }

    @Test
    void confirmAlert_marksConfirmedAtomicallyAndPreventsDuplicateEscalation() {
        UUID alertUuid = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        ScanAlert activeAlert = ScanAlert.builder()
                .id(55L).uuid(alertUuid).confirmationToken(token).badge(badge)
                .status(AlertStatus.ACTIVE).scannedAt(LocalDateTime.now()).expiresAt(Instant.now().plusSeconds(90))
                .latitude(-12.0).longitude(-77.0).build();
        ScanAlert confirmedReloaded = ScanAlert.builder()
                .id(55L).uuid(alertUuid).confirmationToken(token).badge(badge)
                .status(AlertStatus.CONFIRMED).confirmedAt(Instant.now()).confirmedByDni("12345678")
                .scannedAt(activeAlert.getScannedAt()).expiresAt(activeAlert.getExpiresAt())
                .latitude(-12.0).longitude(-77.0).build();

        when(scanAlertRepository.findWithBadgeByUuid(alertUuid))
                .thenReturn(Optional.of(activeAlert))
                .thenReturn(Optional.of(confirmedReloaded));
        when(scanAlertRepository.markConfirmedIfConfirmable(
                eq(alertUuid),
                eq(List.of(AlertStatus.ACTIVE, AlertStatus.ESCALATED)),
                eq(AlertStatus.CONFIRMED),
                any(),
                eq("12345678")
        )).thenReturn(1);

        GuardianAlertDTO result = scanAlertService.confirmAlert(alertUuid, null, "12345678");

        assertEquals(AlertStatus.CONFIRMED, result.getStatus());
        assertNotNull(result.getConfirmedAt());
        assertFalse(result.isAlreadyConfirmed());
        InOrder inOrder = inOrder(scanAlertRepository);
        inOrder.verify(scanAlertRepository).findWithBadgeByUuid(alertUuid);
        inOrder.verify(scanAlertRepository).markConfirmedIfConfirmable(
                eq(alertUuid), eq(List.of(AlertStatus.ACTIVE, AlertStatus.ESCALATED)),
                eq(AlertStatus.CONFIRMED), any(), eq("12345678"));
        inOrder.verify(scanAlertRepository).findWithBadgeByUuid(alertUuid);
    }

    @Test
    void confirmAlert_withAuthenticatedUserAndTokenReloadsAttachedBadgeAfterAtomicConfirm() {
        UUID alertUuid = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        ScanAlert activeAlert = ScanAlert.builder()
                .id(58L).uuid(alertUuid).confirmationToken(token).badge(badge)
                .status(AlertStatus.ACTIVE).scannedAt(LocalDateTime.now()).expiresAt(Instant.now().plusSeconds(90))
                .latitude(-12.0).longitude(-77.0).build();
        ScanAlert reloadedConfirmed = ScanAlert.builder()
                .id(58L).uuid(alertUuid).confirmationToken(token).badge(badge)
                .status(AlertStatus.CONFIRMED).confirmedAt(Instant.now()).confirmedByDni("99999999")
                .scannedAt(activeAlert.getScannedAt()).expiresAt(activeAlert.getExpiresAt())
                .latitude(-12.0).longitude(-77.0).build();

        when(scanAlertRepository.findWithBadgeByUuid(alertUuid))
                .thenReturn(Optional.of(activeAlert))
                .thenReturn(Optional.of(reloadedConfirmed));
        when(scanAlertRepository.markConfirmedIfConfirmable(
                eq(alertUuid),
                eq(List.of(AlertStatus.ACTIVE, AlertStatus.ESCALATED)),
                eq(AlertStatus.CONFIRMED),
                any(),
                eq("99999999")
        )).thenReturn(1);

        GuardianAlertDTO result = scanAlertService.confirmAlert(alertUuid, token, "99999999");

        assertEquals(AlertStatus.CONFIRMED, result.getStatus());
        assertEquals(badge.getUuid(), result.getBadgeUuid());
        assertEquals("Lucia Torres Mendoza", result.getDependentFullName());
        assertFalse(result.isAlreadyConfirmed());
        InOrder inOrder = inOrder(scanAlertRepository);
        inOrder.verify(scanAlertRepository).findWithBadgeByUuid(alertUuid);
        inOrder.verify(scanAlertRepository).markConfirmedIfConfirmable(
                eq(alertUuid), eq(List.of(AlertStatus.ACTIVE, AlertStatus.ESCALATED)),
                eq(AlertStatus.CONFIRMED), any(), eq("99999999"));
        inOrder.verify(scanAlertRepository).findWithBadgeByUuid(alertUuid);
    }

    @Test
    void confirmAlert_rejectsUnauthenticatedRequestEvenWithValidToken() {
        UUID alertUuid = UUID.randomUUID();
        UUID token = UUID.randomUUID();

        assertThrows(AccessDeniedException.class,
                () -> scanAlertService.confirmAlert(alertUuid, token, null));
        assertThrows(AccessDeniedException.class,
                () -> scanAlertService.confirmAlert(alertUuid, token, "   "));
        verifyNoInteractions(scanAlertRepository);
    }

    @Test
    void confirmAlert_allowsConfirmingAfterEscalationAndRefreshesStaleStateOnRace() {
        UUID alertUuid = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        ScanAlert escalated = ScanAlert.builder()
                .id(56L).uuid(alertUuid).confirmationToken(token).badge(badge)
                .status(AlertStatus.ESCALATED).scannedAt(LocalDateTime.now()).expiresAt(Instant.now().minusSeconds(5))
                .latitude(-12.0).longitude(-77.0).build();

        ScanAlert alreadyConfirmedInDb = ScanAlert.builder()
                .id(56L).uuid(alertUuid).confirmationToken(token).badge(badge)
                .status(AlertStatus.CONFIRMED).confirmedAt(Instant.now()).build();

        when(scanAlertRepository.findWithBadgeByUuid(alertUuid))
                .thenReturn(Optional.of(escalated))
                .thenReturn(Optional.of(alreadyConfirmedInDb));
        when(scanAlertRepository.markConfirmedIfConfirmable(
                eq(alertUuid),
                eq(List.of(AlertStatus.ACTIVE, AlertStatus.ESCALATED)),
                eq(AlertStatus.CONFIRMED),
                any(),
                eq("12345678")
        )).thenReturn(0);

        GuardianAlertDTO result = scanAlertService.confirmAlert(alertUuid, token, "12345678");

        assertEquals(AlertStatus.CONFIRMED, result.getStatus());
        assertTrue(result.isAlreadyConfirmed());
        verify(scanAlertRepository, times(2)).findWithBadgeByUuid(alertUuid);
    }

    @Test
    void confirmAlert_rejectsUnauthorizedUserWithoutMatchingToken() {
        UUID alertUuid = UUID.randomUUID();
        ScanAlert activeAlert = ScanAlert.builder()
                .id(55L).uuid(alertUuid).confirmationToken(UUID.randomUUID()).badge(badge)
                .status(AlertStatus.ACTIVE).build();
        when(scanAlertRepository.findWithBadgeByUuid(alertUuid)).thenReturn(Optional.of(activeAlert));

        assertThrows(AccessDeniedException.class,
                () -> scanAlertService.confirmAlert(alertUuid, UUID.randomUUID(), "99999999"));
    }

    @Test
    void processExpiredAlerts_escalatesOnceAndNotifiesAuxiliaryGuardiansOnly() {
        UUID alertUuid = UUID.randomUUID();
        ScanAlert expired = ScanAlert.builder()
                .id(77L).uuid(alertUuid).badge(badge).status(AlertStatus.ACTIVE)
                .scannedAt(LocalDateTime.now().minusSeconds(130))
                .expiresAt(Instant.now().minusSeconds(10))
                .latitude(-12.0464).longitude(-77.0428)
                .photoReport("https://cdn.example.com/rep.jpg")
                .build();
        ScanAlert freshEscalated = ScanAlert.builder()
                .id(77L).uuid(alertUuid).badge(badge).status(AlertStatus.ESCALATED)
                .scannedAt(expired.getScannedAt())
                .expiresAt(expired.getExpiresAt())
                .escalatedAt(Instant.now())
                .latitude(-12.0464).longitude(-77.0428)
                .photoReport("https://cdn.example.com/rep.jpg")
                .build();

        when(scanAlertRepository.findExpiredActiveAlerts(eq(AlertStatus.ACTIVE), any())).thenReturn(List.of(expired));
        when(scanAlertRepository.markEscalatedIfActive(eq(77L), eq(AlertStatus.ACTIVE), eq(AlertStatus.ESCALATED), any()))
                .thenReturn(1)
                .thenReturn(0);
        when(scanAlertRepository.findWithBadgeAndGuardiansById(77L)).thenReturn(Optional.of(freshEscalated));

        int firstPass = scanAlertService.processExpiredAlerts();
        int secondPass = scanAlertService.processExpiredAlerts();

        assertEquals(1, firstPass);
        assertEquals(0, secondPass);
        InOrder inOrder = inOrder(scanAlertRepository, emailOrchestratorService);
        inOrder.verify(scanAlertRepository).markEscalatedIfActive(eq(77L), eq(AlertStatus.ACTIVE), eq(AlertStatus.ESCALATED), any());
        inOrder.verify(scanAlertRepository).findWithBadgeAndGuardiansById(77L);
        inOrder.verify(emailOrchestratorService).sendManageEmail(
                eq("GUARDIANS"), eq(aux1.getUuid()), eq("carlos@example.com"), anyString(), anyString(), eq("AUXILIARY_GUARDIAN")
        );
        verify(scanAlertRepository, times(1)).findWithBadgeAndGuardiansById(77L);
        verify(emailOrchestratorService, never()).sendManageEmail(
                anyString(), any(), eq("ana@example.com"), anyString(), anyString(), eq("AUXILIARY_GUARDIAN")
        );
    }

    @Test
    void modifyingQueries_clearAndFlushPersistenceContextAutomatically() throws NoSuchMethodException {
        Method confirmMethod = ScanAlertRepository.class.getMethod(
                "markConfirmedIfConfirmable",
                UUID.class, List.class, AlertStatus.class, Instant.class, String.class
        );
        Modifying confirmModifying = confirmMethod.getAnnotation(Modifying.class);
        assertNotNull(confirmModifying);
        assertTrue(confirmModifying.clearAutomatically());
        assertTrue(confirmModifying.flushAutomatically());

        Method escalateMethod = ScanAlertRepository.class.getMethod(
                "markEscalatedIfActive",
                Long.class, AlertStatus.class, AlertStatus.class, Instant.class
        );
        Modifying escalateModifying = escalateMethod.getAnnotation(Modifying.class);
        assertNotNull(escalateModifying);
        assertTrue(escalateModifying.clearAutomatically());
        assertTrue(escalateModifying.flushAutomatically());
    }

    @Test
    void sendManualPublicSos_notifiesSelectedPrimaryOrEscalatedAuxiliaryAndBlocksAuxiliaryBeforeEscalation() {
        UUID alertUuid = UUID.randomUUID();
        ScanAlert alert = ScanAlert.builder()
                .id(88L).uuid(alertUuid).confirmationToken(UUID.randomUUID()).badge(badge)
                .status(AlertStatus.ACTIVE).latitude(-12.0464).longitude(-77.0428)
                .photoReport("https://cdn.example.com/rep.jpg")
                .build();

        when(scanAlertRepository.findWithBadgeByUuid(alertUuid)).thenReturn(Optional.of(alert));
        when(scanAlertRepository.save(any(ScanAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        PublicSosDispatchResponseDTO primaryRes = scanAlertService.sendManualPublicSos(
                alertUuid,
                PublicSosDispatchRequestDTO.builder().targetRole("PRIMARY").latitude(-12.05).longitude(-77.05).build()
        );
        assertEquals("Se ha notificado al apoderado titular. La ubicación fue enviada correctamente.", primaryRes.getMessage());
        verify(emailOrchestratorService, times(1)).sendManageEmail(
                eq("GUARDIANS"), eq(primary.getUuid()), eq("ana@example.com"), anyString(), anyString(), eq("PRIMARY_GUARDIAN")
        );

        assertThrows(AccessDeniedException.class, () -> scanAlertService.sendManualPublicSos(
                alertUuid,
                PublicSosDispatchRequestDTO.builder().targetRole("AUXILIARY").auxiliaryIndex(0).build()
        ));

        alert.setStatus(AlertStatus.ESCALATED);
        PublicSosDispatchResponseDTO auxRes = scanAlertService.sendManualPublicSos(
                alertUuid,
                PublicSosDispatchRequestDTO.builder().targetRole("AUXILIARY").auxiliaryIndex(0).build()
        );
        assertEquals("Se ha notificado al apoderado auxiliar 1. La ubicación fue enviada correctamente.", auxRes.getMessage());
        verify(emailOrchestratorService, times(1)).sendManageEmail(
                eq("GUARDIANS"), eq(aux1.getUuid()), eq("carlos@example.com"), anyString(), anyString(), eq("AUXILIARY_GUARDIAN")
        );
    }

    @Test
    void part2_persistsEscapedEncounterDescriptionAndNotifiesPrimaryWithoutRequiringDniOrPhone() {
        UUID alertUuid = UUID.randomUUID();
        ScanAlert activeAlert = ScanAlert.builder()
                .id(90L).uuid(alertUuid).badge(badge).status(AlertStatus.ACTIVE)
                .scannedAt(LocalDateTime.now()).expiresAt(Instant.now().plusSeconds(110))
                .latitude(-12.0464).longitude(-77.0428)
                .dniReporter("anónimo").fullNameReporter("anónimo").phoneReporter("anónimo")
                .build();

        when(scanAlertRepository.findByUuid(alertUuid)).thenReturn(Optional.of(activeAlert));
        when(scanAlertRepository.save(any(ScanAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        ScanAlertPart2RequestDTO req = ScanAlertPart2RequestDTO.builder()
                .encounterDescription("  Cerca de la entrada <script>alert(1)</script> tranquilo  ")
                .build();

        scanAlertService.processAndSendAlertPart2(alertUuid, req);

        assertEquals("Cerca de la entrada <script>alert(1)</script> tranquilo", activeAlert.getEncounterDescription());
        verify(emailOrchestratorService, times(1)).sendManageEmail(
                eq("GUARDIANS"),
                eq(primary.getUuid()),
                eq("ana@example.com"),
                anyString(),
                argThat(html -> html.contains("Cerca de la entrada &lt;script&gt;alert(1)&lt;/script&gt; tranquilo")
                        && !html.contains("<script>")
                        && html.contains("https://www.google.com/maps?q=-12.046400,-77.042800")),
                eq("PRIMARY_GUARDIAN")
        );
    }

    @Test
    void processAndSendAlert_missingCoordsAndDescription_rendersSafeFallbacksWithoutBrokenMapLink() throws Exception {
        ScanAlertRequestDTO request = ScanAlertRequestDTO.builder()
                .latitude(0.0).longitude(0.0).nameDevice("Chrome").ipAddress("127.0.0.1")
                .faceVector(new float[128]).build();
        MockMultipartFile file = new MockMultipartFile("file", "capture.jpg", "image/jpeg", new byte[]{1, 2});

        when(imageStorageService.uploadImage(any(), eq("reports"))).thenReturn("https://cdn.example.com/rep.jpg");
        when(scanAlertMapper.toModel(any())).thenReturn(new ScanAlert());
        when(scanAlertRepository.save(any(ScanAlert.class))).thenAnswer(inv -> {
            ScanAlert a = inv.getArgument(0);
            a.setId(101L);
            if (a.getUuid() == null) a.setUuid(UUID.randomUUID());
            return a;
        });

        scanAlertService.processAndSendAlert(badge, file, request);

        verify(emailOrchestratorService, times(1)).sendManageEmail(
                eq("GUARDIANS"),
                eq(primary.getUuid()),
                eq("ana@example.com"),
                anyString(),
                argThat(html -> html.contains("Sin descripción adicional")
                        && html.contains("Ubicación GPS no disponible")
                        && !html.contains("google.com/maps?q=0.0")),
                eq("PRIMARY_GUARDIAN")
        );
    }

    @Test
    void alertEmails_keepLiteralTemplateTokensInEncounterDescriptionUnexpanded() {
        UUID alertUuid = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        String literalTokens = "Nota {{url_confirmacion}} y {{bloque_ubicacion}} y {{seccion_ubicacion}}";
        ScanAlert alert = ScanAlert.builder()
                .id(91L).uuid(alertUuid).confirmationToken(token).badge(badge)
                .status(AlertStatus.ACTIVE)
                .scannedAt(LocalDateTime.now()).expiresAt(Instant.now().plusSeconds(110))
                .latitude(-12.0464).longitude(-77.0428)
                .photoReport("https://cdn.example.com/rep.jpg")
                .encounterDescription(literalTokens)
                .dniReporter("anónimo").fullNameReporter("anónimo").phoneReporter("999888777")
                .build();

        when(scanAlertRepository.findWithBadgeByUuid(alertUuid)).thenReturn(Optional.of(alert));
        when(scanAlertRepository.findByUuid(alertUuid)).thenReturn(Optional.of(alert));
        when(scanAlertRepository.save(any(ScanAlert.class))).thenAnswer(inv -> inv.getArgument(0));

        scanAlertService.sendManualPublicSos(
                alertUuid,
                PublicSosDispatchRequestDTO.builder().targetRole("PRIMARY").build()
        );
        scanAlertService.processAndSendAlertPart2(
                alertUuid,
                ScanAlertPart2RequestDTO.builder().encounterDescription(literalTokens).build()
        );

        ArgumentCaptor<String> htmlCaptor = ArgumentCaptor.forClass(String.class);
        verify(emailOrchestratorService, times(2)).sendManageEmail(
                eq("GUARDIANS"), eq(primary.getUuid()), eq("ana@example.com"), anyString(), htmlCaptor.capture(), eq("PRIMARY_GUARDIAN")
        );

        String sosHtml = htmlCaptor.getAllValues().get(0);
        String expectedConfirmUrl = "http://localhost:5173/notificaciones?alert=" + alertUuid + "&token=" + token;
        String descriptionParagraph = "<p style=\"font-size:14px;color:#2d3748;margin:0;\">" + literalTokens + "</p>";
        assertTrue(sosHtml.contains(descriptionParagraph));
        assertEquals(1, sosHtml.split(Pattern.quote(expectedConfirmUrl), -1).length - 1);
        assertEquals(1, sosHtml.split("Ver ubicación en Google Maps", -1).length - 1);

        String part2Html = htmlCaptor.getAllValues().get(1);
        String part2DescriptionParagraph = "<p style=\"margin:0;color:#2d3748;\">" + literalTokens + "</p>";
        assertTrue(part2Html.contains(part2DescriptionParagraph));
        assertEquals(1, part2Html.split("Ver ubicación en Google Maps", -1).length - 1);
    }
}
