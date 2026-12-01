package com.spottrack.platform.shared.infrastructure.seeder;

import com.spottrack.platform.analytics.application.commandservices.ActivityReportCommandService;
import com.spottrack.platform.analytics.application.commandservices.MaintenanceQuoteCommandService;
import com.spottrack.platform.analytics.application.commandservices.ROIProjectionCommandService;
import com.spottrack.platform.analytics.domain.model.commands.DetectHighDemandSlotCommand;
import com.spottrack.platform.analytics.domain.model.commands.DetectLowDemandSlotCommand;
import com.spottrack.platform.analytics.domain.model.commands.RecommendTransferCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestADetailedMaintenanceQuoteCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestDowntimeCostCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestEarningsCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestPercentageComparisonCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestPreventiveCostCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestRoiCommand;
import com.spottrack.platform.analytics.domain.model.commands.RequestSparePartsCommand;
import com.spottrack.platform.analytics.domain.repositories.ActivityReportRepository;
import com.spottrack.platform.gym.application.commandServices.EquipmentCommandService;
import com.spottrack.platform.gym.application.commandServices.GymCommandService;
import com.spottrack.platform.gym.domain.model.commands.AddBranchCommand;
import com.spottrack.platform.gym.domain.model.commands.AddDniToWhitelistCommand;
import com.spottrack.platform.gym.domain.model.commands.AddZoneCommand;
import com.spottrack.platform.gym.domain.model.commands.CreateGym;
import com.spottrack.platform.gym.domain.model.commands.DecomissionEquipment;
import com.spottrack.platform.gym.domain.model.commands.DefineMaintenanceThresholdCommand;
import com.spottrack.platform.gym.domain.model.commands.RegisterEquipment;
import com.spottrack.platform.gym.domain.model.valueobjects.BranchId;
import com.spottrack.platform.gym.domain.model.valueobjects.ManufacturerId;
import com.spottrack.platform.gym.domain.model.valueobjects.ZoneId;
import com.spottrack.platform.iam.application.commandservices.RoleCommandService;
import com.spottrack.platform.iam.application.commandservices.UserCommandService;
import com.spottrack.platform.iam.domain.model.commands.RegisterTechnicianCommand;
import com.spottrack.platform.iam.domain.model.commands.SeedRolesCommand;
import com.spottrack.platform.iam.domain.model.commands.SignUpCommand;
import com.spottrack.platform.iam.domain.model.entities.Role;
import com.spottrack.platform.iam.domain.model.valueobjects.Roles;
import com.spottrack.platform.iam.domain.repositories.RoleRepository;
import com.spottrack.platform.iam.domain.repositories.UserRepository;
import com.spottrack.platform.maintenance.application.commandServices.MaintenanceCommandService;
import com.spottrack.platform.maintenance.application.commandServices.SparePartCommandService;
import com.spottrack.platform.maintenance.domain.model.commands.AssignTechnicalTicket;
import com.spottrack.platform.maintenance.domain.model.commands.CompleteMaintenance;
import com.spottrack.platform.maintenance.domain.model.commands.CreateSparePart;
import com.spottrack.platform.maintenance.domain.model.commands.CreateTechnicalTicketCommand;
import com.spottrack.platform.maintenance.domain.model.commands.RegisterMaintenanceCompletion;
import com.spottrack.platform.maintenance.domain.model.commands.RegisterSparePartUsage;
import com.spottrack.platform.maintenance.domain.model.commands.RequestMaintenance;
import com.spottrack.platform.maintenance.domain.model.valueobjects.MaintenanceId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TechnicalTicketId;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketPriority;
import com.spottrack.platform.maintenance.domain.model.valueobjects.TicketType;
import com.spottrack.platform.membership.application.commandservices.MembershipCommandService;
import com.spottrack.platform.membership.domain.model.aggregates.Membership;
import com.spottrack.platform.membership.domain.model.aggregates.Payment;
import com.spottrack.platform.membership.domain.model.commands.ActivateMembershipCommand;
import com.spottrack.platform.membership.domain.model.commands.CreateMembershipCommand;
import com.spottrack.platform.membership.domain.model.valueobjects.MembershipTier;
import com.spottrack.platform.membership.domain.model.valueobjects.PaymentId;
import com.spottrack.platform.membership.domain.model.valueobjects.PaymentPurpose;
import com.spottrack.platform.membership.domain.model.valueobjects.PaymentStatus;
import com.spottrack.platform.membership.domain.repositories.PaymentRepository;
import com.spottrack.platform.monitoring.application.commandServices.AnomalyCommandService;
import com.spottrack.platform.monitoring.application.commandServices.CameraSensorCommandService;
import com.spottrack.platform.monitoring.application.commandServices.MotionSensorCommandService;
import com.spottrack.platform.monitoring.domain.model.commands.MarkMotionSensorDisconnectedCommand;
import com.spottrack.platform.monitoring.domain.model.commands.RegisterCameraSensorCommand;
import com.spottrack.platform.monitoring.domain.model.commands.RegisterMotionSensorCommand;
import com.spottrack.platform.monitoring.domain.model.commands.ReportAnomalyCommand;
import com.spottrack.platform.monitoring.interfaces.events.SessionTimeCalculatedAnalyticsIntegrationEvent;
import com.spottrack.platform.profiles.application.commandservices.AdminCommandService;
import com.spottrack.platform.profiles.application.commandservices.BusinessProfileCommandService;
import com.spottrack.platform.profiles.application.commandservices.ClientCommandService;
import com.spottrack.platform.profiles.application.queryservices.AdminQueryService;
import com.spottrack.platform.profiles.application.queryservices.ClientQueryService;
import com.spottrack.platform.profiles.domain.model.commands.AssociateClientWithGymCommand;
import com.spottrack.platform.profiles.domain.model.commands.CreateBusinessProfileCommand;
import com.spottrack.platform.profiles.domain.model.commands.UpdateAdminProfileCommand;
import com.spottrack.platform.profiles.domain.model.commands.UpdateClientProfileCommand;
import com.spottrack.platform.profiles.domain.model.queries.GetAdminByUserIdQuery;
import com.spottrack.platform.profiles.domain.model.queries.GetClientByUserIdQuery;
import com.spottrack.platform.profiles.domain.model.valueobjects.AdminId;
import com.spottrack.platform.profiles.domain.model.valueobjects.BusinessInfo;
import com.spottrack.platform.profiles.domain.model.valueobjects.EmailAddress;
import com.spottrack.platform.profiles.domain.model.valueobjects.PhoneNumber;
import com.spottrack.platform.reservation.application.commandServices.ReservationCommandService;
import com.spottrack.platform.reservation.domain.model.commands.CancelReservation;
import com.spottrack.platform.reservation.domain.model.commands.EndReservation;
import com.spottrack.platform.reservation.domain.model.commands.InitiateExpressReservation;
import com.spottrack.platform.reservation.domain.model.commands.StartReservationTimer;
import com.spottrack.platform.reservation.domain.model.valueobjects.TimeInterval;
import com.spottrack.platform.routine.application.commandservices.RoutineCommandService;
import com.spottrack.platform.routine.application.commandservices.RoutineSessionCommandService;
import com.spottrack.platform.routine.domain.model.commands.AddExerciseBlockCommand;
import com.spottrack.platform.routine.domain.model.commands.CompleteRoutineCommand;
import com.spottrack.platform.routine.domain.model.commands.CreateRoutineCommand;
import com.spottrack.platform.routine.domain.model.commands.MarkRoutineMissedCommand;
import com.spottrack.platform.routine.domain.model.commands.SetExerciseBlockCompletionCommand;
import com.spottrack.platform.routine.domain.model.commands.StartRoutineCommand;
import com.spottrack.platform.routine.domain.model.valueobjects.ExerciseName;
import com.spottrack.platform.routine.domain.model.valueobjects.ExerciseType;
import com.spottrack.platform.routine.domain.model.valueobjects.RoutineName;
import com.spottrack.platform.shared.application.commandservices.AlertCommandService;
import com.spottrack.platform.shared.application.queryservices.AlertQueryService;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.domain.model.commands.ResolveAlertCommand;
import com.spottrack.platform.shared.domain.model.queries.GetAlertsByAdminUserIdQuery;
import com.spottrack.platform.shared.domain.model.valueobjects.AlertStatusFilter;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import com.spottrack.platform.shared.domain.model.valueobjects.Money;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Time;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Opt-in "light" seeder (profile "seed-light") meant for the deployed backend: three gym chains on
 * active plans (PLATINUM, MID, BASIC), two technician logins per chain and about thirty members with
 * realistic Peruvian data. Every bounded context gets some data: equipment usage, sensors, spare-part
 * stock, maintenance tickets in every stage, quotes, activity reports, ROI projections, alerts,
 * reservations and routines.
 *
 * It mirrors {@link MegaDataSeeder} at roughly a fifth of the volume, so it finishes in seconds and
 * leaves a small footprint on a shared database.
 *
 * Run with: SPRING_PROFILES_ACTIVE=prod,seed-light. Every account uses the password "spottrack26".
 * The seeder skips itself if {@value #MARKER_EMAIL} exists, so restarts with the profile on are safe.
 */
@Component
@Profile("seed-light")
@Slf4j
public class LightDataSeeder {

    private static final String MARKER_EMAIL = "carla.benites@andesfitness.pe";
    private static final String PASSWORD = "spottrack26";
    private static final String MANUFACTURER_ID = "00000000-0000-0000-0000-000000000001";
    private static final long RANDOM_SEED = 20261201L;
    /** Seeded usage sessions are spread over this many past days. */
    private static final int USAGE_HISTORY_DAYS = 21;

    // ── Catalog ──────────────────────────────────────────────────────────────

    private record AdminSpec(String email, String firstName, String lastName, String phone, String dni,
                             String company, String ruc, String street, String city, String district,
                             MembershipTier tier, String gymName, List<BranchSpec> branches,
                             List<String[]> technicians, int clients) {}

    private record BranchSpec(String name, String address, double size) {}

    private record Machine(String name, String zone, String model, double price, String partName, double partPrice) {}

    private static final Map<String, Integer> ZONE_CAPACITY = Map.of("Cardio", 20, "Fuerza", 18, "Peso Libre", 12);

    private static final List<Machine> CATALOG = List.of(
            new Machine("Cinta de Correr", "Cardio", "Life Fitness T5", 4800, "Banda de rodamiento", 180),
            new Machine("Elíptica", "Cardio", "Precor EFX 835", 3200, "Rodamiento de pedal", 65),
            new Machine("Bicicleta Estática", "Cardio", "Keiser M3i", 1900, "Correa de transmisión", 45),
            new Machine("Remo", "Cardio", "Concept2 RowErg", 1600, "Cadena", 55),
            new Machine("Prensa de Piernas", "Fuerza", "Hammer Strength PL", 2800, "Rodamiento lineal", 90),
            new Machine("Polea Cruzada", "Fuerza", "Matrix Aura G3", 3900, "Cable de acero", 60),
            new Machine("Jalón al Pecho", "Fuerza", "Cybex Prestige", 2300, "Cable de acero", 60),
            new Machine("Rack de Sentadillas", "Peso Libre", "Rogue RML-490", 1500, "Seguro de barra", 30),
            new Machine("Banco Press", "Peso Libre", "Hammer Strength Flat", 900, "Tapizado", 70));

    private static final List<AdminSpec> ADMINS = List.of(
            new AdminSpec(MARKER_EMAIL, "Carla", "Benites", "987654321", "72000001",
                    "Andes Fitness S.A.C.", "20612345671", "Av. José Pardo 610", "Lima", "Miraflores",
                    MembershipTier.PLATINUM, "Andes Fitness", List.of(
                    new BranchSpec("Andes Fitness Miraflores", "Av. José Pardo 610, Miraflores", 1.2),
                    new BranchSpec("Andes Fitness San Borja", "Av. San Luis 2450, San Borja", 0.8)),
                    List.of(new String[]{"Jorge", "Huamán"}, new String[]{"Lourdes", "Condori"}), 12),
            new AdminSpec("martin.huerta@pulsogym.pe", "Martín", "Huerta", "976543210", "72000002",
                    "Pulso Gym E.I.R.L.", "20612345682", "Av. Carlos Izaguirre 815", "Lima", "Los Olivos",
                    MembershipTier.MID, "Pulso Gym", List.of(
                    new BranchSpec("Pulso Gym Los Olivos", "Av. Carlos Izaguirre 815, Los Olivos", 1.0),
                    new BranchSpec("Pulso Gym San Miguel", "Av. La Marina 2355, San Miguel", 0.7)),
                    List.of(new String[]{"Iván", "Navarro"}, new String[]{"Gisela", "Pinto"}), 10),
            new AdminSpec("rosa.mamani@kallpatraining.pe", "Rosa", "Mamani", "965432109", "72000003",
                    "Kallpa Training S.A.C.", "20612345693", "Av. Angamos Este 1820", "Lima", "Surquillo",
                    MembershipTier.BASIC, "Kallpa Training", List.of(
                    new BranchSpec("Kallpa Training Surquillo", "Av. Angamos Este 1820, Surquillo", 0.8)),
                    List.of(new String[]{"Pedro", "Mamani"}, new String[]{"Ana", "Torres"}), 8));

    private static final List<String> FIRST_NAMES = List.of(
            "Andrea", "Luis", "María", "José", "Valeria", "Diego", "Camila", "Sebastián", "Lucía", "Mateo",
            "Daniela", "Alonso", "Fernanda", "Gabriel", "Ximena", "Rodrigo", "Paola", "Joaquín", "Mariana", "Bruno");

    private static final List<String> LAST_NAMES = List.of(
            "Quispe", "Flores", "Rodríguez", "Sánchez", "García", "Rojas", "Huamán", "Chávez", "Torres", "Ramírez",
            "Mendoza", "Díaz", "Castro", "Vásquez", "Gutiérrez", "Salazar", "Córdova", "Espinoza");

    private static final List<String> EMAIL_DOMAINS = List.of("gmail.com", "hotmail.com", "outlook.com");

    private record RoutineTemplate(String name, List<Object[]> blocks) {}

    private static final List<RoutineTemplate> ROUTINES = List.of(
            new RoutineTemplate("Full Body Principiante", List.of(
                    new Object[]{"Caminata en cinta", ExerciseType.CARDIO, 1, 10},
                    new Object[]{"Sentadilla goblet", ExerciseType.STRENGTH, 3, 12},
                    new Object[]{"Press de pecho en máquina", ExerciseType.STRENGTH, 3, 10},
                    new Object[]{"Estiramiento general", ExerciseType.FLEXIBILITY, 1, 1})),
            new RoutineTemplate("Pierna y Glúteo", List.of(
                    new Object[]{"Prensa de piernas", ExerciseType.STRENGTH, 4, 12},
                    new Object[]{"Hip thrust", ExerciseType.STRENGTH, 4, 10},
                    new Object[]{"Bicicleta estática", ExerciseType.CARDIO, 1, 15})),
            new RoutineTemplate("Torso Hipertrofia", List.of(
                    new Object[]{"Press banca", ExerciseType.STRENGTH, 4, 8},
                    new Object[]{"Jalón al pecho", ExerciseType.STRENGTH, 4, 10},
                    new Object[]{"Cruce de poleas", ExerciseType.STRENGTH, 3, 12})),
            new RoutineTemplate("Cardio HIIT 30'", List.of(
                    new Object[]{"Remo intervalos", ExerciseType.CARDIO, 6, 1},
                    new Object[]{"Elíptica a ritmo alto", ExerciseType.CARDIO, 4, 3},
                    new Object[]{"Burpees", ExerciseType.CARDIO, 4, 15})));

    // ── Seed-time state ──────────────────────────────────────────────────────

    private static final class SeededEquipment {
        String id;
        String name;
        String zoneId;
        String branchId;
        String branchName;
        Machine machine;
        double usageMinutes;
        int downtimeMinutes;
        boolean touchedByMaintenance;
    }

    private static final class SeededGym {
        Long adminUserId;
        String gymId;
        final List<SeededEquipment> equipment = new ArrayList<>();
        final List<String> technicianIds = new ArrayList<>();
        final Map<String, Long> technicianUserIds = new HashMap<>();
        /** Spare-part id by branch id and part name. */
        final Map<String, String> sparePartIds = new HashMap<>();
        final List<Long> clientIds = new ArrayList<>();
    }

    private final Random random = new Random(RANDOM_SEED);
    private final Set<String> usedEmails = new HashSet<>();
    private int dniCounter = 72100000;
    private final Map<String, Integer> stats = new LinkedHashMap<>();

    private final RoleCommandService roleCommandService;
    private final UserCommandService userCommandService;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AdminQueryService adminQueryService;
    private final AdminCommandService adminCommandService;
    private final ClientQueryService clientQueryService;
    private final ClientCommandService clientCommandService;
    private final BusinessProfileCommandService businessProfileCommandService;
    private final MembershipCommandService membershipCommandService;
    private final PaymentRepository paymentRepository;
    private final GymCommandService gymCommandService;
    private final EquipmentCommandService equipmentCommandService;
    private final MotionSensorCommandService motionSensorCommandService;
    private final CameraSensorCommandService cameraSensorCommandService;
    private final AnomalyCommandService anomalyCommandService;
    private final MaintenanceCommandService maintenanceCommandService;
    private final SparePartCommandService sparePartCommandService;
    private final MaintenanceQuoteCommandService maintenanceQuoteCommandService;
    private final ActivityReportCommandService activityReportCommandService;
    private final ActivityReportRepository activityReportRepository;
    private final ROIProjectionCommandService roiProjectionCommandService;
    private final AlertCommandService alertCommandService;
    private final AlertQueryService alertQueryService;
    private final ReservationCommandService reservationCommandService;
    private final RoutineCommandService routineCommandService;
    private final RoutineSessionCommandService routineSessionCommandService;
    private final ApplicationEventPublisher eventPublisher;
    private final com.spottrack.platform.shared.application.time.GymClock gymClock;

    public LightDataSeeder(RoleCommandService roleCommandService,
                           UserCommandService userCommandService,
                           UserRepository userRepository,
                           RoleRepository roleRepository,
                           AdminQueryService adminQueryService,
                           AdminCommandService adminCommandService,
                           ClientQueryService clientQueryService,
                           ClientCommandService clientCommandService,
                           BusinessProfileCommandService businessProfileCommandService,
                           MembershipCommandService membershipCommandService,
                           PaymentRepository paymentRepository,
                           GymCommandService gymCommandService,
                           EquipmentCommandService equipmentCommandService,
                           MotionSensorCommandService motionSensorCommandService,
                           CameraSensorCommandService cameraSensorCommandService,
                           AnomalyCommandService anomalyCommandService,
                           MaintenanceCommandService maintenanceCommandService,
                           SparePartCommandService sparePartCommandService,
                           MaintenanceQuoteCommandService maintenanceQuoteCommandService,
                           ActivityReportCommandService activityReportCommandService,
                           ActivityReportRepository activityReportRepository,
                           ROIProjectionCommandService roiProjectionCommandService,
                           AlertCommandService alertCommandService,
                           AlertQueryService alertQueryService,
                           ReservationCommandService reservationCommandService,
                           RoutineCommandService routineCommandService,
                           RoutineSessionCommandService routineSessionCommandService,
                           ApplicationEventPublisher eventPublisher,
                           com.spottrack.platform.shared.application.time.GymClock gymClock) {
        this.roleCommandService = roleCommandService;
        this.userCommandService = userCommandService;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.adminQueryService = adminQueryService;
        this.adminCommandService = adminCommandService;
        this.clientQueryService = clientQueryService;
        this.clientCommandService = clientCommandService;
        this.businessProfileCommandService = businessProfileCommandService;
        this.membershipCommandService = membershipCommandService;
        this.paymentRepository = paymentRepository;
        this.gymCommandService = gymCommandService;
        this.equipmentCommandService = equipmentCommandService;
        this.motionSensorCommandService = motionSensorCommandService;
        this.cameraSensorCommandService = cameraSensorCommandService;
        this.anomalyCommandService = anomalyCommandService;
        this.maintenanceCommandService = maintenanceCommandService;
        this.sparePartCommandService = sparePartCommandService;
        this.maintenanceQuoteCommandService = maintenanceQuoteCommandService;
        this.activityReportCommandService = activityReportCommandService;
        this.activityReportRepository = activityReportRepository;
        this.roiProjectionCommandService = roiProjectionCommandService;
        this.alertCommandService = alertCommandService;
        this.alertQueryService = alertQueryService;
        this.reservationCommandService = reservationCommandService;
        this.routineCommandService = routineCommandService;
        this.routineSessionCommandService = routineSessionCommandService;
        this.eventPublisher = eventPublisher;
        this.gymClock = gymClock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(25)
    public void seed(ApplicationReadyEvent event) {
        if (userRepository.existsByUsername(MARKER_EMAIL)) {
            log.info("[LightDataSeeder] {} already exists, skipping.", MARKER_EMAIL);
            return;
        }
        long started = System.currentTimeMillis();
        log.info("[LightDataSeeder] Starting light seed...");
        roleCommandService.handle(new SeedRolesCommand());

        var gyms = new ArrayList<SeededGym>();
        for (var spec : ADMINS) {
            var gym = seedAdminAndGym(spec);
            seedTechnicians(gym, spec);
            for (var equipment : gym.equipment) {
                seedSensors(equipment);
                seedUsage(equipment);
                seedMaintenance(gym, equipment);
            }
            for (var equipment : gym.equipment) adjustActivityReport(equipment);
            seedRoiProjections(gym, spec);
            seedIncidents(gym);
            seedClients(gym, spec);
            gyms.add(gym);
        }
        seedCrossGymClients(gyms);
        for (var gym : gyms) {
            seedReservations(gym);
            for (var clientId : gym.clientIds) seedRoutines(clientId);
            resolveSomeAlerts(gym);
        }

        log.info("[LightDataSeeder] Done in {}s: {}", (System.currentTimeMillis() - started) / 1000, stats);
        log.info("[LightDataSeeder] Admin logins (password '{}'): {}", PASSWORD,
                ADMINS.stream().map(a -> a.email() + " [" + a.tier() + ", DNI " + a.dni() + "]").toList());
    }

    // ── Admins, memberships, gyms ────────────────────────────────────────────

    private SeededGym seedAdminAndGym(AdminSpec spec) {
        var userId = signUp(spec.email(), Roles.ROLE_ADMIN);
        var admin = adminQueryService.handle(new GetAdminByUserIdQuery(userId))
                .orElseThrow(() -> new IllegalStateException("Admin profile not found after sign-up: " + spec.email()));
        adminCommandService.handle(new UpdateAdminProfileCommand(new AdminId(admin.getId()), spec.firstName(), spec.lastName(),
                new PhoneNumber(spec.phone()), new com.spottrack.platform.profiles.domain.model.valueobjects.Dni(spec.dni())));
        soft("business profile " + spec.company(), () -> businessProfileCommandService.handle(new CreateBusinessProfileCommand(userId,
                new BusinessInfo(spec.company(), spec.ruc(), spec.company().endsWith("E.I.R.L.") ? "E.I.R.L." : "S.A.C.",
                        new PhoneNumber(spec.phone()), new EmailAddress(spec.email()), spec.street(), spec.city(), spec.district()))));
        count("admins");

        var today = LocalDate.now();
        var membership = createActiveMembership(userId, spec.tier(), today.minusDays(15 + random.nextInt(10)), today.plusDays(20 + random.nextInt(20)));
        savePayment(userId, membership, spec.tier());

        var gym = new SeededGym();
        gym.adminUserId = userId;
        gym.gymId = require(gymCommandService.handle(new CreateGym(spec.gymName(), userId)), "gym " + spec.gymName()).getId().uuid();
        for (var branch : spec.branches()) {
            seedBranch(gym, branch);
        }
        count("gyms");
        return gym;
    }

    private Membership createActiveMembership(Long userId, MembershipTier tier, LocalDate start, LocalDate end) {
        var membership = require(membershipCommandService.handle(new CreateMembershipCommand(userId, tier, tier.toMoney(), start, end)), "membership");
        require(membershipCommandService.handle(new ActivateMembershipCommand(membership.getMembershipId())), "membership activation");
        count("memberships");
        return membership;
    }

    /** Written straight to the repository: going through PaymentCommandService would open a Stripe checkout. */
    private void savePayment(Long userId, Membership membership, MembershipTier tier) {
        var transactionId = "seed_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        paymentRepository.save(new Payment(null, new PaymentId(), userId, null, membership.getMembershipId().uuid(),
                tier, tier.toMoney(), PaymentStatus.CONFIRMED, transactionId, PaymentPurpose.NEW_MEMBERSHIP));
        count("payments");
    }

    private void seedBranch(SeededGym gym, BranchSpec spec) {
        var branchId = require(gymCommandService.handle(new AddBranchCommand(gym.gymId, spec.name(), spec.address())), "branch " + spec.name())
                .getId().uuid();
        count("branches");
        var zoneIds = new LinkedHashMap<String, String>();
        for (var zone : ZONE_CAPACITY.keySet().stream().sorted().toList()) {
            zoneIds.put(zone, require(gymCommandService.handle(new AddZoneCommand(zone,
                    (int) Math.round(ZONE_CAPACITY.get(zone) * spec.size()), new BranchId(branchId))), "zone " + zone).getId().uuid());
            count("zones");
        }
        for (var machine : CATALOG) {
            var equipment = new SeededEquipment();
            equipment.machine = machine;
            equipment.branchId = branchId;
            equipment.branchName = spec.name();
            equipment.zoneId = zoneIds.get(machine.zone());
            equipment.name = "%s · %s".formatted(machine.name(), spec.name());
            equipment.id = require(equipmentCommandService.handle(new RegisterEquipment(equipment.name, EquipmentStatus.AVAILABLE,
                    machine.model(), new ManufacturerId(MANUFACTURER_ID), new ZoneId(equipment.zoneId),
                    new Money(BigDecimal.valueOf(machine.price()), "USD"), LocalDate.now().plusDays(30 + random.nextInt(90)))),
                    "equipment " + equipment.name).getId().uuid();
            gym.equipment.add(equipment);
            count("equipment");
        }
        seedSpareParts(gym, branchId);
    }

    /** One stock line per part the branch's machines use; a couple start close to their minimum so usage raises a low-stock alert. */
    private void seedSpareParts(SeededGym gym, String branchId) {
        for (var partName : CATALOG.stream().map(Machine::partName).distinct().toList()) {
            int minimum = 2 + random.nextInt(3);
            int quantity = random.nextDouble() < 0.25 ? minimum + 1 : minimum + 4 + random.nextInt(8);
            var part = sparePartCommandService.handle(new CreateSparePart(gym.gymId, branchId, partName, quantity, minimum, gym.adminUserId));
            if (part instanceof Result.Success<com.spottrack.platform.maintenance.domain.model.aggregates.SparePart, ?> created) {
                gym.sparePartIds.put(branchId + "|" + partName, created.value().getSparePartId().uuid());
                count("spareParts");
            } else {
                log.debug("[LightDataSeeder] Spare part {} skipped: {}", partName, ((Result.Failure<?, ?>) part).error());
            }
        }
    }

    /** Technician logins tied to the gym's admin, so "assigned to me" shows real tickets when they sign in. */
    private void seedTechnicians(SeededGym gym, AdminSpec spec) {
        var domain = spec.email().substring(spec.email().indexOf('@') + 1);
        for (var name : spec.technicians()) {
            var email = (stripAccents(name[0]) + "." + stripAccents(name[1])).toLowerCase() + "@" + domain;
            var registered = require(userCommandService.handle(new RegisterTechnicianCommand(email, PASSWORD, name[0], name[1], gym.adminUserId)),
                    "technician " + email);
            var technicianId = registered.getRight();
            gym.technicianIds.add(technicianId);
            gym.technicianUserIds.put(technicianId, registered.getLeft().getId());
            count("technicians");
        }
    }

    // ── Sensors, usage, maintenance, analytics ───────────────────────────────

    private void seedSensors(SeededEquipment e) {
        soft("motion sensor", () -> motionSensorCommandService.handle(new RegisterMotionSensorCommand(e.id, null)));
        count("motionSensors");
        if (e.machine.zone().equals("Cardio")) {
            soft("camera sensor", () -> cameraSensorCommandService.handle(new RegisterCameraSensorCommand(e.id)));
            count("cameraSensors");
        }
    }

    /** Same integration event monitoring publishes when a session ends; analytics builds the activity report from it. */
    private void seedUsage(SeededEquipment e) {
        boolean cardio = e.machine.zone().equals("Cardio");
        int sessions = 6 + random.nextInt(cardio ? 18 : 10);
        double meanMinutes = cardio ? 25 : 15;
        for (int s = 0; s < sessions; s++) {
            long seconds = (long) Math.max(180, (meanMinutes + random.nextGaussian() * meanMinutes * 0.4) * 60);
            e.usageMinutes += seconds / 60.0;
            var gymStart = UsageTimeline.start(UsageTimeline.recentDay(random, USAGE_HISTORY_DAYS, gymClock), seconds, random);
            eventPublisher.publishEvent(new SessionTimeCalculatedAnalyticsIntegrationEvent(
                    UUID.randomUUID().toString(), e.id, LocalTime.ofSecondOfDay(seconds),
                    gymClock.toStorage(gymStart), gymClock.toStorage(gymStart.plusSeconds(seconds))));
        }
        stats.merge("usageSessions", sessions, Integer::sum);
    }

    private void seedMaintenance(SeededGym gym, SeededEquipment e) {
        double roll = random.nextDouble();
        if (roll < 0.25) {
            maintenanceTicket(gym, e, TicketType.PREVENTIVE, TicketPriority.LOW,
                    "Mantenimiento preventivo: limpieza, lubricación y calibración", Stage.COMPLETED);
        } else if (roll < 0.40) {
            maintenanceTicket(gym, e, TicketType.CORRECTIVE, e.machine.partPrice() > 150 ? TicketPriority.HIGH : TicketPriority.MEDIUM,
                    "Falla reportada: " + e.machine.partName().toLowerCase() + " dañado(a)", Stage.COMPLETED);
        } else if (roll < 0.48) {
            maintenanceTicket(gym, e, TicketType.CORRECTIVE, TicketPriority.HIGH, "Equipo no enciende tras corte de luz", Stage.IN_PROGRESS);
        } else if (roll < 0.56) {
            maintenanceTicket(gym, e, TicketType.PREVENTIVE, TicketPriority.MEDIUM, "Revisión programada mensual", Stage.OPEN);
        } else if (roll < 0.58) {
            soft("decommission", () -> equipmentCommandService.handle(new DecomissionEquipment(
                    new com.spottrack.platform.gym.domain.model.valueobjects.EquipmentId(e.id), EquipmentStatus.DECOMMISSIONED)));
            e.touchedByMaintenance = true;
            e.downtimeMinutes += 7 * 16 * 60;
            count("decommissioned");
        }
    }

    private enum Stage { OPEN, IN_PROGRESS, COMPLETED }

    private void maintenanceTicket(SeededGym gym, SeededEquipment e, TicketType type, TicketPriority priority, String description, Stage stage) {
        e.touchedByMaintenance = true;
        var maintenance = require(maintenanceCommandService.handle(new RequestMaintenance(
                new com.spottrack.platform.maintenance.domain.model.valueobjects.EquipmentId(e.id), "SYSTEM", description)), "maintenance request");
        var ticket = require(maintenanceCommandService.handle(new CreateTechnicalTicketCommand(maintenance.getId().uuid(), priority, type)), "ticket");
        count("tickets" + stage);

        double labor = Math.round((type == TicketType.PREVENTIVE ? 40 + random.nextDouble() * 35 : 80 + random.nextDouble() * 160) * 100) / 100.0;
        int partsUsed = type == TicketType.CORRECTIVE ? 1 + random.nextInt(e.machine.partPrice() > 150 ? 1 : 2) : 0;
        if (type == TicketType.CORRECTIVE) {
            maintenanceQuoteCommandService.handle(new RequestADetailedMaintenanceQuoteCommand(
                    e.id, labor, "USD", "CORRECTIVE", e.machine.partName(), partsUsed, e.machine.partPrice()))
                    .ifPresent(q -> maintenanceQuoteCommandService.handle(q.getId(),
                            new RequestSparePartsCommand(e.machine.partName(), partsUsed, e.machine.partPrice())));
            e.downtimeMinutes += 240 + random.nextInt(2400);
        } else {
            maintenanceQuoteCommandService.handle(new RequestADetailedMaintenanceQuoteCommand(e.id, labor, "USD", "PREVENTIVE", "n/a", 1, 0.0))
                    .ifPresent(q -> maintenanceQuoteCommandService.handle(q.getId(), new RequestPreventiveCostCommand(labor, "USD")));
            e.downtimeMinutes += 120;
        }
        count("quotes");

        if (stage == Stage.OPEN) return;
        var technicianId = gym.technicianIds.get(random.nextInt(gym.technicianIds.size()));
        require(maintenanceCommandService.handle(new AssignTechnicalTicket(ticket.getTicketId(), technicianId)), "ticket assignment");

        // Parts can only be taken from stock while the ticket is in progress.
        var sparePartId = gym.sparePartIds.get(e.branchId + "|" + e.machine.partName());
        if (partsUsed > 0 && sparePartId != null) {
            var usage = sparePartCommandService.handle(new RegisterSparePartUsage(ticket.getTicketId().uuid(), sparePartId, partsUsed,
                    gym.technicianUserIds.get(technicianId)));
            if (usage instanceof Result.Success<?, ?>) count("sparePartUsages");
            else log.debug("[LightDataSeeder] Spare part usage skipped: {}", ((Result.Failure<?, ?>) usage).error());
        }
        if (stage == Stage.IN_PROGRESS) return;

        require(maintenanceCommandService.handle(new RegisterMaintenanceCompletion(
                new TechnicalTicketId(ticket.getTicketId().uuid()), new MaintenanceId(ticket.getMaintenanceId()),
                type == TicketType.PREVENTIVE ? "Preventivo completado sin observaciones"
                        : "Reemplazo de " + e.machine.partName().toLowerCase() + " y prueba de funcionamiento",
                BigDecimal.valueOf(labor))), "maintenance completion");
        require(maintenanceCommandService.handle(new CompleteMaintenance(ticket.getTicketId())), "ticket resolution");
    }

    private void adjustActivityReport(SeededEquipment e) {
        var report = activityReportRepository.findByEquipmentId(e.id);
        if (report.isEmpty()) return;
        var reportId = report.get().getId();
        if (e.downtimeMinutes > 0) {
            activityReportCommandService.handle(reportId, new RequestDowntimeCostCommand(e.downtimeMinutes,
                    e.touchedByMaintenance ? "Fallas y mantenimiento" : "Sin incidencias"));
        }
        activityReportCommandService.handle(reportId, new RequestPercentageComparisonCommand(
                Math.round((random.nextGaussian() * 15) * 10) / 10.0));
        count("activityReports");
    }

    private void seedRoiProjections(SeededGym gym, AdminSpec spec) {
        for (var branch : spec.branches()) {
            var units = gym.equipment.stream().filter(e -> e.branchName.equals(branch.name())).toList();
            double usageHours = units.stream().mapToDouble(e -> e.usageMinutes).sum() / 60.0;
            double earnings = Math.round(usageHours * 1.8 * 30 * 100) / 100.0;
            double investment = units.stream().mapToDouble(e -> e.machine.price()).sum();
            double roi = Math.round((earnings - investment * 0.02) / investment * 10000) / 100.0;
            var projection = roiProjectionCommandService.handle(new RequestRoiCommand(roi));
            if (projection.isEmpty()) continue;
            var id = projection.get().getId();
            roiProjectionCommandService.handle(id, new RequestDowntimeCostCommand(units.stream().mapToInt(e -> e.downtimeMinutes).sum(), branch.name()));
            roiProjectionCommandService.handle(id, new RequestEarningsCommand(earnings));
            if (branch.size() >= 1.0) {
                roiProjectionCommandService.handle(id, new DetectHighDemandSlotCommand(branch.name() + " 18:00-21:00", (int) (40 * branch.size())));
            } else {
                roiProjectionCommandService.handle(id, new DetectLowDemandSlotCommand(branch.name() + " 10:00-16:00", (int) (12 * branch.size())));
                units.stream().min((a, b) -> Double.compare(a.usageMinutes, b.usageMinutes)).ifPresent(idle ->
                        roiProjectionCommandService.handle(id, new RecommendTransferCommand("Trasladar " + idle.name, spec.branches().get(0).name())));
            }
            count("roiProjections");
        }
    }

    /** Anomaly reports raise CRITICAL alerts, sensor disconnections and past-due thresholds raise WARNING ones. */
    private void seedIncidents(SeededGym gym) {
        var candidates = new ArrayList<>(gym.equipment.stream().filter(e -> !e.touchedByMaintenance).toList());
        java.util.Collections.shuffle(candidates, random);
        int next = 0;
        if (next < candidates.size()) {
            var e = candidates.get(next++);
            e.touchedByMaintenance = true;
            soft("anomaly", () -> anomalyCommandService.handle(new ReportAnomalyCommand("SEED-LIGHT-" + UUID.randomUUID(), e.id, e.zoneId,
                    List.of("Vibración inusual detectada durante el uso", "Ruido metálico en el mecanismo",
                            "Pantalla no responde", "Olor a quemado en el motor").get(random.nextInt(4)))));
            count("anomalies");
        }
        if (next < candidates.size()) {
            var e = candidates.get(next++);
            e.touchedByMaintenance = true;
            var sensor = motionSensorCommandService.handle(new RegisterMotionSensorCommand(e.id, null));
            // Registration fails when the sensor already exists; the repository lookup isn't needed then.
            if (sensor instanceof Result.Success<?, ?> success) {
                var motionSensor = (com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor) success.value();
                soft("disconnect", () -> motionSensorCommandService.handle(new MarkMotionSensorDisconnectedCommand(motionSensor.getId())));
            }
            count("sensorDisconnections");
        }
        if (next < candidates.size()) {
            var e = candidates.get(next);
            soft("threshold", () -> equipmentCommandService.handle(new DefineMaintenanceThresholdCommand(
                    new com.spottrack.platform.gym.domain.model.valueobjects.EquipmentId(e.id), LocalDate.now().minusDays(1 + random.nextInt(5)))));
            count("pastDueThresholds");
        }
    }

    private void resolveSomeAlerts(SeededGym gym) {
        for (var alert : alertQueryService.handle(new GetAlertsByAdminUserIdQuery(gym.adminUserId, AlertStatusFilter.PENDING, null, null))) {
            if (!alert.isResolved() && random.nextDouble() < 0.4) {
                soft("resolve alert", () -> alertCommandService.handle(new ResolveAlertCommand(alert.getId(), gym.adminUserId)));
                count("resolvedAlerts");
            }
        }
    }

    // ── Clients, reservations, routines ──────────────────────────────────────

    private void seedClients(SeededGym gym, AdminSpec spec) {
        for (int i = 0; i < spec.clients(); i++) {
            var first = FIRST_NAMES.get(random.nextInt(FIRST_NAMES.size()));
            var last = LAST_NAMES.get(random.nextInt(LAST_NAMES.size()));
            gym.clientIds.add(seedClient(gym.gymId, uniqueEmail(first, last), first, last));
        }
        // DNIs the gym already registered whose owners haven't signed up yet.
        for (int i = 0; i < 2; i++) {
            whitelist(gym.gymId, nextDni());
            count("pendingWhitelistDnis");
        }
    }

    private Long seedClient(String gymId, String email, String firstName, String lastName) {
        var dni = nextDni();
        whitelist(gymId, dni);
        var userId = signUp(email, Roles.ROLE_CLIENT);
        var client = clientQueryService.handle(new GetClientByUserIdQuery(userId))
                .orElseThrow(() -> new IllegalStateException("Client profile not found after sign-up: " + email));
        clientCommandService.handle(new UpdateClientProfileCommand(new com.spottrack.platform.profiles.domain.model.valueobjects.ClientId(client.getId()),
                firstName, lastName, new PhoneNumber("9" + (10000000 + random.nextInt(89999999))),
                new com.spottrack.platform.profiles.domain.model.valueobjects.Dni(dni)));
        soft("associate " + email, () -> clientCommandService.handle(new AssociateClientWithGymCommand(client.getId(), gymId)));
        count("clients");
        return client.getId();
    }

    /** Two members per chain also train at the next one, so the gym switcher has something to switch between. */
    private void seedCrossGymClients(List<SeededGym> gyms) {
        for (int g = 0; g < gyms.size(); g++) {
            var from = gyms.get(g);
            var to = gyms.get((g + 1) % gyms.size());
            for (int i = 0; i < Math.min(2, from.clientIds.size()); i++) {
                var clientId = from.clientIds.get(i);
                var client = clientQueryService.handle(new com.spottrack.platform.profiles.domain.model.queries.GetClientByIdQuery(
                        new com.spottrack.platform.profiles.domain.model.valueobjects.ClientId(clientId)));
                if (client.isEmpty()) continue;
                whitelist(to.gymId, client.get().getPersonInfo().dni().getDNI());
                soft("cross-gym association", () -> clientCommandService.handle(new AssociateClientWithGymCommand(clientId, to.gymId)));
                count("crossGymMembers");
            }
        }
    }

    /**
     * A few past reservations (ended or cancelled) per member, then two live ones per gym. Only
     * equipment no maintenance or incident touched is used, so it's AVAILABLE.
     */
    private void seedReservations(SeededGym gym) {
        var reservable = gym.equipment.stream().filter(e -> !e.touchedByMaintenance).toList();
        if (reservable.isEmpty()) return;
        for (var clientId : gym.clientIds) {
            int history = random.nextInt(4);
            for (int r = 0; r < history; r++) {
                var reservation = reserve(clientId, reservable.get(random.nextInt(reservable.size())).id);
                if (reservation == null) continue;
                if (random.nextDouble() < 0.8) {
                    soft("end reservation", () -> reservationCommandService.handle(new EndReservation(reservation.getId())));
                    count("reservationsEnded");
                } else {
                    soft("cancel reservation", () -> reservationCommandService.handle(new CancelReservation(reservation.getId())));
                    count("reservationsCancelled");
                }
            }
        }
        for (int i = 0; i < Math.min(Math.min(2, gym.clientIds.size()), reservable.size()); i++) {
            var reservation = reserve(gym.clientIds.get(i), reservable.get(i).id);
            if (reservation == null) continue;
            soft("start timer", () -> reservationCommandService.handle(new StartReservationTimer(reservation.getId(), 30 + 15 * random.nextInt(3))));
            count("reservationsActive");
        }
    }

    private com.spottrack.platform.reservation.domain.model.aggregates.Reservation reserve(Long clientId, String equipmentId) {
        int startHour = 6 + random.nextInt(15);
        var result = reservationCommandService.handle(new InitiateExpressReservation(
                new com.spottrack.platform.reservation.domain.model.valueobjects.ClientId(clientId),
                new com.spottrack.platform.reservation.domain.model.valueobjects.EquipmentId(equipmentId),
                new TimeInterval(Time.valueOf(LocalTime.of(startHour, 0)), Time.valueOf(LocalTime.of(startHour + 1, 0)))));
        if (result instanceof Result.Success<com.spottrack.platform.reservation.domain.model.aggregates.Reservation, ?> success) {
            return success.value();
        }
        log.debug("[LightDataSeeder] Reservation skipped: {}", ((Result.Failure<?, ?>) result).error());
        return null;
    }

    /** About six in ten members have one routine with a few completed, missed or in-progress sessions. */
    private void seedRoutines(Long clientId) {
        if (random.nextDouble() < 0.4) return;
        var routineClientId = new com.spottrack.platform.routine.domain.model.valueobjects.ClientId(clientId);
        var template = ROUTINES.get(random.nextInt(ROUTINES.size()));
        var routineResult = routineCommandService.handle(new CreateRoutineCommand(new RoutineName(template.name()), routineClientId));
        if (!(routineResult instanceof Result.Success<com.spottrack.platform.routine.domain.model.aggregates.Routine, ?> created)) return;
        var routineId = created.value().getId();
        var blockIds = new ArrayList<Long>();
        for (int b = 0; b < template.blocks().size(); b++) {
            var block = template.blocks().get(b);
            var blockResult = routineCommandService.handle(new AddExerciseBlockCommand(routineId, new ExerciseName((String) block[0]),
                    (ExerciseType) block[1], b + 1, (int) block[2], (int) block[3]));
            if (blockResult instanceof Result.Success<com.spottrack.platform.routine.domain.model.entities.ExerciseBlock, ?> added) {
                blockIds.add(added.value().getId());
            }
        }
        count("routines");

        int sessions = 2 + random.nextInt(4);
        for (int s = 0; s < sessions; s++) {
            var sessionResult = routineSessionCommandService.handle(new StartRoutineCommand(routineId, routineClientId));
            if (!(sessionResult instanceof Result.Success<com.spottrack.platform.routine.domain.model.aggregates.RoutineSession, ?> started)) break;
            var sessionId = started.value().getId();
            boolean last = s == sessions - 1;
            if (last && random.nextDouble() < 0.4) {
                // Left in progress, half the blocks ticked off.
                for (int b = 0; b < blockIds.size() / 2; b++) {
                    var blockId = blockIds.get(b);
                    soft("block completion", () -> routineSessionCommandService.handle(new SetExerciseBlockCompletionCommand(sessionId, routineClientId, blockId, true)));
                }
                count("routineSessionsInProgress");
            } else if (random.nextDouble() < 0.2) {
                soft("missed", () -> routineSessionCommandService.handle(new MarkRoutineMissedCommand(sessionId, routineClientId)));
                count("routineSessionsMissed");
            } else {
                for (var blockId : blockIds) {
                    soft("block completion", () -> routineSessionCommandService.handle(new SetExerciseBlockCompletionCommand(sessionId, routineClientId, blockId, true)));
                }
                soft("complete routine", () -> routineSessionCommandService.handle(new CompleteRoutineCommand(sessionId, routineClientId)));
                count("routineSessionsCompleted");
            }
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private Long signUp(String email, Roles roleName) {
        var role = roleRepository.findByName(roleName).orElseGet(() -> new Role(roleName));
        return require(userCommandService.handle(new SignUpCommand(email, PASSWORD, List.of(role))), "sign-up " + email).getId();
    }

    private void whitelist(String gymId, String dni) {
        gymCommandService.handle(new AddDniToWhitelistCommand(gymId, new com.spottrack.platform.gym.domain.model.valueobjects.Dni(dni)));
    }

    private String nextDni() {
        return String.valueOf(dniCounter++);
    }

    private String uniqueEmail(String first, String last) {
        var base = (stripAccents(first) + "." + stripAccents(last)).toLowerCase();
        var domain = EMAIL_DOMAINS.get(random.nextInt(EMAIL_DOMAINS.size()));
        var email = base + "@" + domain;
        for (int n = 2; usedEmails.contains(email) || userRepository.existsByUsername(email); n++) {
            email = base + n + "@" + domain;
        }
        usedEmails.add(email);
        return email;
    }

    private static String stripAccents(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private void count(String key) {
        stats.merge(key, 1, Integer::sum);
    }

    /** For steps whose failure shouldn't abort the whole seed (duplicates, state-machine guards). */
    private void soft(String step, Supplier<?> action) {
        try {
            var result = action.get();
            if (result instanceof Result.Failure<?, ?> failure) {
                log.debug("[LightDataSeeder] Step '{}' skipped: {}", step, failure.error());
            }
        } catch (RuntimeException ex) {
            log.warn("[LightDataSeeder] Step '{}' failed: {}", step, ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T require(Result<T, ?> result, String step) {
        if (result instanceof Result.Success<T, ?> success) {
            return success.value();
        }
        throw new IllegalStateException("[LightDataSeeder] Failed at " + step + ": " + ((Result.Failure<T, ?>) result).error());
    }
}
