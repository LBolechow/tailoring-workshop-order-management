package pl.lukbol.dyplom.unitTests;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import pl.lukbol.dyplom.DTOs.notification.NotificationRequestDTO;
import pl.lukbol.dyplom.DTOs.response.ApiResponseDTO;
import pl.lukbol.dyplom.classes.Notification;
import pl.lukbol.dyplom.classes.User;
import pl.lukbol.dyplom.common.Messages;
import pl.lukbol.dyplom.exceptions.ApplicationException;
import pl.lukbol.dyplom.repositories.NotificationRepository;
import pl.lukbol.dyplom.repositories.UserRepository;
import pl.lukbol.dyplom.services.NotificationService;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private Authentication authentication;

    @Mock
    private UserDetails userDetails;

    @InjectMocks
    private NotificationService notificationService;

    private User user;
    private User sender;
    private User participant;

    @BeforeEach
    void setUp() {
        user = new User("Jan Kowalski", "jan@test.pl", "haslo", false);
        user.setId(1L);
        user.setNotifications(new ArrayList<>(List.of(
                new Notification("Powiadomienie 1"),
                new Notification("Powiadomienie 2")
        )));

        sender = new User("Admin", "admin@test.pl", "haslo", true);

        participant = new User("Pracownik", "pracownik@test.pl", "haslo", true);
        participant.setId(2L);
        participant.setNotifications(new ArrayList<>());
    }

    @Test
    void removeAlerts_shouldDeleteByUserIdWithoutLoadingCollection() {
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(userDetails.getUsername()).thenReturn("jan@test.pl");
        when(userRepository.findByEmail("jan@test.pl")).thenReturn(user);

        ApiResponseDTO result = notificationService.removeAlerts(authentication);

        verify(notificationRepository).deleteAllByUserId(1L);
        verify(userRepository, never()).save(any());
        assertThat(result.message()).isEqualTo(Messages.ALERTS_REMOVED_MSG);
    }

    @Test
    void removeAlerts_shouldThrowUserNotFoundException_whenUserNotFound() {
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(userDetails.getUsername()).thenReturn("nieistnieje@test.pl");
        when(userRepository.findByEmail("nieistnieje@test.pl")).thenReturn(null);

        assertThatThrownBy(() -> notificationService.removeAlerts(authentication))
                .isInstanceOf(ApplicationException.UserNotFoundException.class)
                .hasMessage(Messages.USER_NOT_FOUND_BY_EMAIL);

        verify(notificationRepository, never()).deleteAllByUserId(any());
        verify(userRepository, never()).save(any());
    }

    @Test
    void createNotification_shouldSaveNotificationWithoutLoadingParticipantsCollections() {
        NotificationRequestDTO dto = new NotificationRequestDTO("Nowe zadanie!", List.of(2L));
        when(userRepository.findByEmail("admin@test.pl")).thenReturn(sender);
        when(userRepository.findByIdIn(List.of(2L))).thenReturn(List.of(participant));
        List<Notification> saved = recordSavedNotifications();

        ApiResponseDTO result = notificationService.createNotification("admin@test.pl", dto);

        assertThat(saved).hasSize(1);
        assertThat(saved.get(0).getDescription()).isEqualTo("Nowe zadanie!");
        assertThat(saved.get(0).getCreator()).isEqualTo("Admin");
        assertThat(saved.get(0).getUser()).isSameAs(participant);
        assertThat(participant.getNotifications()).isEmpty();
        verify(notificationRepository).saveAll(anyList());
        verify(userRepository, never()).save(any());
        assertThat(result.message()).isEqualTo(Messages.NOTIFICATION_CREATED_SUCCESS_MSG);
    }

    @Test
    void createNotification_shouldSaveOneBatchForMultipleParticipants() {
        User participant2 = new User("Pracownik2", "pracownik2@test.pl", "haslo", true);
        participant2.setId(3L);
        participant2.setNotifications(new ArrayList<>());
        NotificationRequestDTO dto = new NotificationRequestDTO("Wazne info!", List.of(2L, 3L));
        when(userRepository.findByEmail("admin@test.pl")).thenReturn(sender);
        when(userRepository.findByIdIn(List.of(2L, 3L))).thenReturn(List.of(participant, participant2));
        List<Notification> saved = recordSavedNotifications();

        notificationService.createNotification("admin@test.pl", dto);

        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(Notification::getUser).containsExactly(participant, participant2);
        verify(notificationRepository, times(1)).saveAll(anyList());
        verify(userRepository, never()).save(any());
    }

    @Test
    void createNotification_shouldThrowWhenParticipantsAreMissing() {
        NotificationRequestDTO dto = new NotificationRequestDTO("Test", List.of());
        when(userRepository.findByEmail("admin@test.pl")).thenReturn(sender);
        when(userRepository.findByIdIn(List.of())).thenReturn(List.of());

        assertThatThrownBy(() -> notificationService.createNotification("admin@test.pl", dto))
                .isInstanceOf(ApplicationException.ParticipantsListIsEmptyException.class)
                .hasMessage(Messages.PARTICIPANTS_LIST_IS_EMPTY);

        verify(notificationRepository, never()).saveAll(any());
    }

    @Test
    void createNotification_shouldRejectUnknownSender() {
        NotificationRequestDTO dto = new NotificationRequestDTO("Test", List.of(2L));
        when(userRepository.findByEmail("missing@test.pl")).thenReturn(null);

        assertThatThrownBy(() -> notificationService.createNotification("missing@test.pl", dto))
                .isInstanceOf(ApplicationException.UserNotFoundException.class)
                .hasMessage(Messages.USER_NOT_FOUND_BY_EMAIL);

        verify(userRepository, never()).findByIdIn(any());
        verify(notificationRepository, never()).saveAll(any());
    }

    @Test
    void createNotification_shouldUseSameDateForBatch() {
        NotificationRequestDTO dto = new NotificationRequestDTO("Test", List.of(2L));
        when(userRepository.findByEmail("admin@test.pl")).thenReturn(sender);
        when(userRepository.findByIdIn(List.of(2L))).thenReturn(List.of(participant));
        List<Notification> saved = recordSavedNotifications();

        notificationService.createNotification("admin@test.pl", dto);

        assertThat(saved.get(0).getDate()).isNotNull();
        assertThat(saved.get(0).getUser()).isSameAs(participant);
    }

    private List<Notification> recordSavedNotifications() {
        List<Notification> saved = new ArrayList<>();
        when(notificationRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<Notification> batch = invocation.getArgument(0);
            saved.addAll(batch);
            return batch;
        });
        return saved;
    }
}
