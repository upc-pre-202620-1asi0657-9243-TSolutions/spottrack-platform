package com.spottrack.platform.monitoring.application.internal.simulation;

import com.spottrack.platform.gym.interfaces.acl.EquipmentSnapshot;
import com.spottrack.platform.gym.interfaces.acl.GymContextFacade;
import com.spottrack.platform.monitoring.application.internal.commandservices.GymSimulationCommandServiceImpl;
import com.spottrack.platform.monitoring.application.internal.queryservices.GymSimulationQueryServiceImpl;
import com.spottrack.platform.monitoring.application.ports.BrokerCredentialProvisioner;
import com.spottrack.platform.monitoring.application.ports.BrokerProvisioningException;
import com.spottrack.platform.monitoring.application.ports.PayloadProfileCatalog;
import com.spottrack.platform.monitoring.application.ports.SimulationSettings;
import com.spottrack.platform.monitoring.domain.model.aggregates.GymSimulationSetting;
import com.spottrack.platform.monitoring.domain.model.aggregates.MotionSensor;
import com.spottrack.platform.monitoring.domain.model.aggregates.SensorPairing;
import com.spottrack.platform.monitoring.domain.model.commands.ProvisionSimulatedSensorCommand;
import com.spottrack.platform.monitoring.domain.model.commands.UpdateGymSimulationCommand;
import com.spottrack.platform.monitoring.domain.model.queries.GetGymSimulationQuery;
import com.spottrack.platform.monitoring.domain.model.queries.GetSimulatedDevicesQuery;
import com.spottrack.platform.monitoring.domain.model.valueobjects.EquipmentId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.MotionSensorId;
import com.spottrack.platform.monitoring.domain.model.valueobjects.SimulatedDevice;
import com.spottrack.platform.monitoring.domain.repositories.GymSimulationSettingRepository;
import com.spottrack.platform.monitoring.domain.repositories.MotionSensorRepository;
import com.spottrack.platform.monitoring.testsupport.InMemorySensorPairingRepository;
import com.spottrack.platform.shared.application.result.ApplicationError;
import com.spottrack.platform.shared.application.result.Result;
import com.spottrack.platform.shared.domain.model.valueobjects.EquipmentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GymSimulationServicesTest {

    private static final String S1 = "11111111-1111-1111-1111-111111111111";
    private static final String S2 = "22222222-2222-2222-2222-222222222222";
    private static final String S_OTHER_GYM = "33333333-3333-3333-3333-333333333333";
    private static final SimulationSettings SETTINGS = new SimulationSettings("test-token");

    private final Map<String, GymSimulationSetting> settingsByGym = new HashMap<>();
    private MotionSensorRepository sensors;
    private InMemorySensorPairingRepository pairings;
    private GymContextFacade gym;
    private BrokerCredentialProvisioner provisioner;
    private GymSimulationCommandServiceImpl commandService;
    private GymSimulationQueryServiceImpl queryService;

    @BeforeEach
    void setUp() {
        sensors = mock(MotionSensorRepository.class);
        pairings = new InMemorySensorPairingRepository();
        gym = mock(GymContextFacade.class);
        provisioner = mock(BrokerCredentialProvisioner.class);
        var allSensors = List.of(sensor(S1, "eq-1", null), sensor(S2, "eq-2", "compact-emulator"), sensor(S_OTHER_GYM, "eq-9", null));
        when(sensors.findAll()).thenReturn(allSensors);
        allSensors.forEach(s -> when(sensors.findByMotionSensorId(s.getMotionSensorId())).thenReturn(Optional.of(s)));
        when(gym.findEquipmentSnapshotsByGymId("gym-1")).thenReturn(List.of(equipment("eq-1"), equipment("eq-2")));
        when(gym.findEquipmentSnapshotsByGymId("gym-2")).thenReturn(List.of(equipment("eq-9")));
        when(gym.resolveGymIdForEquipment("eq-1")).thenReturn(Optional.of("gym-1"));
        when(gym.resolveGymIdForEquipment("eq-9")).thenReturn(Optional.of("gym-2"));
        commandService = commandServiceWith(SETTINGS);
        queryService = new GymSimulationQueryServiceImpl(settingRepository(), directory(SETTINGS), SETTINGS);
    }

    private GymSimulationCommandServiceImpl commandServiceWith(SimulationSettings settings) {
        return new GymSimulationCommandServiceImpl(settingRepository(), sensors, directory(settings), provisioner, settings, gym);
    }

    private SimulatedSensorDirectory directory(SimulationSettings settings) {
        var catalog = mock(PayloadProfileCatalog.class);
        when(catalog.effectiveProfile(any())).thenAnswer(i -> i.getArgument(0) == null ? "default" : i.getArgument(0));
        return new SimulatedSensorDirectory(sensors, pairings, gym, catalog, settings);
    }

    private GymSimulationSettingRepository settingRepository() {
        return new GymSimulationSettingRepository() {
            @Override
            public GymSimulationSetting save(GymSimulationSetting setting) {
                settingsByGym.put(setting.getGymId(), setting);
                return setting;
            }

            @Override
            public Optional<GymSimulationSetting> findByGymId(String gymId) {
                return Optional.ofNullable(settingsByGym.get(gymId));
            }

            @Override
            public List<GymSimulationSetting> findAllEnabled() {
                return settingsByGym.values().stream().filter(GymSimulationSetting::isEnabled).toList();
            }
        };
    }

    // --- enabling / disabling ---

    @Test
    void enablingProvisionsEverySensorOfTheGymWithItsDerivedPassword() {
        var result = commandService.handle(new UpdateGymSimulationCommand("gym-1", true));

        assertTrue(result.isSuccess());
        var status = result.getOrElse(null);
        assertTrue(status.enabled());
        assertEquals(2, status.sensorCount());
        verify(provisioner).provision(S1, SETTINGS.devicePassword(S1));
        verify(provisioner).provision(S2, SETTINGS.devicePassword(S2));
        verify(provisioner, never()).provision(S_OTHER_GYM, SETTINGS.devicePassword(S_OTHER_GYM));
        assertTrue(settingsByGym.get("gym-1").isEnabled());
    }

    @Test
    void enablingSucceedsWhenSomeAccountsCouldNotBeProvisionedYetAndRollsNothingBack() {
        doThrow(new BrokerProvisioningException("no broker reachable")).when(provisioner).provision(S2, SETTINGS.devicePassword(S2));

        var result = commandService.handle(new UpdateGymSimulationCommand("gym-1", true));

        assertTrue(result.isSuccess());
        assertTrue(settingsByGym.get("gym-1").isEnabled());
        verify(provisioner).provision(S1, SETTINGS.devicePassword(S1));
        verify(provisioner, never()).revoke(anyString());
    }

    @Test
    void enablingFailsOnlyWhenNoAccountCouldBeProvisioned() {
        doThrow(new BrokerProvisioningException("no broker reachable")).when(provisioner).provision(anyString(), anyString());

        var result = commandService.handle(new UpdateGymSimulationCommand("gym-1", true));

        assertTrue(result.isFailure());
        assertTrue(settingsByGym.get("gym-1") == null || !settingsByGym.get("gym-1").isEnabled());
        verify(provisioner, never()).revoke(anyString());
    }

    @Test
    void disablingRevokesTheSimulatedAccountsAndStopsTheFeed() {
        commandService.handle(new UpdateGymSimulationCommand("gym-1", true));

        var result = commandService.handle(new UpdateGymSimulationCommand("gym-1", false));

        assertTrue(result.isSuccess());
        assertFalse(result.getOrElse(null).enabled());
        verify(provisioner).revoke(S1);
        verify(provisioner).revoke(S2);
        assertTrue(queryService.handle(new GetSimulatedDevicesQuery()).isEmpty());
    }

    @Test
    void enablingWithoutAnApiTokenIsRefusedBeforeTouchingTheBrokers() {
        var result = commandServiceWith(new SimulationSettings("")).handle(new UpdateGymSimulationCommand("gym-1", true));

        var failure = (Result.Failure<?, ApplicationError>) result;
        assertEquals("BUSINESS_RULE_VIOLATION", failure.error().code());
        verify(provisioner, never()).provision(anyString(), anyString());
    }

    @Test
    void sensorsWithALiveQrPairingAreLeftToTheirRealDevice() {
        pairings.save(SensorPairing.issue(new MotionSensorId(S2), "hash", LocalDateTime.now(), Duration.ofMinutes(15)));

        var result = commandService.handle(new UpdateGymSimulationCommand("gym-1", true));

        assertEquals(1, result.getOrElse(null).sensorCount());
        verify(provisioner, never()).provision(eq(S2), any());
        verify(provisioner).provision(S1, SETTINGS.devicePassword(S1));
    }

    // --- feed ---

    @Test
    void feedListsOnlyTheSensorsOfEnabledGyms() {
        commandService.handle(new UpdateGymSimulationCommand("gym-1", true));
        commandService.handle(new UpdateGymSimulationCommand("gym-2", false));

        var devices = queryService.handle(new GetSimulatedDevicesQuery());

        assertEquals(List.of(
                new SimulatedDevice(S1, S1, SETTINGS.devicePassword(S1), "default"),
                new SimulatedDevice(S2, S2, SETTINGS.devicePassword(S2), "compact-emulator")), devices);
        assertFalse(devices.toString().contains(SETTINGS.devicePassword(S1)));
    }

    @Test
    void gymStatusDefaultsToDisabled() {
        var status = queryService.handle(new GetGymSimulationQuery("gym-1"));

        assertFalse(status.enabled());
        assertEquals(2, status.sensorCount());
    }

    // --- sensors registered later ---

    @Test
    void sensorRegisteredInAnEnabledGymIsProvisioned() {
        settingsByGym.put("gym-1", new GymSimulationSetting(1L, "gym-1", true));

        var result = commandService.handle(new ProvisionSimulatedSensorCommand(new MotionSensorId(S1)));

        assertEquals(Boolean.TRUE, result.getOrElse(null));
        verify(provisioner).provision(S1, SETTINGS.devicePassword(S1));
    }

    @Test
    void sensorRegisteredInAGymWithoutSimulationIsNotProvisioned() {
        var result = commandService.handle(new ProvisionSimulatedSensorCommand(new MotionSensorId(S_OTHER_GYM)));

        assertEquals(Boolean.FALSE, result.getOrElse(null));
        verify(provisioner, never()).provision(anyString(), anyString());
    }

    // --- reconciliation ---

    @Test
    void reconciliationEnsuresTheAccountsOfTheEnabledGymsOnly() {
        settingsByGym.put("gym-1", new GymSimulationSetting(1L, "gym-1", true));
        settingsByGym.put("gym-2", new GymSimulationSetting(2L, "gym-2", false));

        var checked = reconciler(SETTINGS).reconcile();

        assertEquals(2, checked);
        verify(provisioner).ensureProvisioned(Map.of(S1, SETTINGS.devicePassword(S1), S2, SETTINGS.devicePassword(S2)));
    }

    @Test
    void reconciliationOfABrokerRecreatesTheEnabledAccountsOnThatBroker() {
        settingsByGym.put("gym-2", new GymSimulationSetting(2L, "gym-2", true));

        reconciler(SETTINGS).reconcileBroker("ssl://10.0.0.2:8883");

        verify(provisioner).reprovisionOn("ssl://10.0.0.2:8883", Map.of(S_OTHER_GYM, SETTINGS.devicePassword(S_OTHER_GYM)));
        verify(provisioner, never()).ensureProvisioned(any());
    }

    @Test
    void reconciliationSkipsSensorsWithALiveQrPairing() {
        settingsByGym.put("gym-1", new GymSimulationSetting(1L, "gym-1", true));
        pairings.save(SensorPairing.issue(new MotionSensorId(S2), "hash", LocalDateTime.now(), Duration.ofMinutes(15)));

        reconciler(SETTINGS).reconcile();

        verify(provisioner).ensureProvisioned(Map.of(S1, SETTINGS.devicePassword(S1)));
    }

    @Test
    void reconciliationDoesNothingWithoutEnabledGymsOrWithoutAToken() {
        assertEquals(0, reconciler(SETTINGS).reconcile());
        settingsByGym.put("gym-1", new GymSimulationSetting(1L, "gym-1", true));
        assertEquals(0, reconciler(new SimulationSettings("")).reconcile());
        assertEquals(0, reconciler(new SimulationSettings("")).reconcileBroker("ssl://10.0.0.1:8883"));

        verify(provisioner, never()).ensureProvisioned(any());
        verify(provisioner, never()).reprovisionOn(anyString(), any());
    }

    private SimulatedBrokerAccountReconciler reconciler(SimulationSettings settings) {
        return new SimulatedBrokerAccountReconciler(settingRepository(), directory(settings), provisioner, settings);
    }

    private static MotionSensor sensor(String id, String equipmentId, String profile) {
        var now = LocalDateTime.now();
        return new MotionSensor(1L, new MotionSensorId(id), new EquipmentId(equipmentId), now, false, now, null, profile);
    }

    private static EquipmentSnapshot equipment(String id) {
        return new EquipmentSnapshot(id, "Bike", "B-1", EquipmentStatus.AVAILABLE, "zone-1");
    }
}
