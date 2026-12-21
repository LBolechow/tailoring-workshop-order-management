package pl.lukbol.dyplom.integrationTests;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import pl.lukbol.dyplom.DTOs.notification.NotificationRequestDTO;
import pl.lukbol.dyplom.classes.Conversation;
import pl.lukbol.dyplom.classes.Material;
import pl.lukbol.dyplom.classes.Message;
import pl.lukbol.dyplom.classes.Order;
import pl.lukbol.dyplom.classes.Role;
import pl.lukbol.dyplom.classes.User;
import pl.lukbol.dyplom.repositories.ConversationRepository;
import pl.lukbol.dyplom.repositories.MessageRepository;
import pl.lukbol.dyplom.repositories.NotificationRepository;
import pl.lukbol.dyplom.repositories.OrderRepository;
import pl.lukbol.dyplom.services.NotificationService;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
@Import(NotificationService.class)
class NPlusOneFetchIntegrationTest {

    @Autowired private EntityManager entityManager;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ConversationRepository conversationRepository;
    @Autowired private MessageRepository messageRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationService notificationService;

    private User saveUser(String name, String email, Role role) {
        User user = new User(name, email, "encoded", true);
        user.setRole(role);
        entityManager.persist(user);
        return user;
    }

    private Role saveRole(String name) {
        Role role = new Role(name);
        entityManager.persist(role);
        return role;
    }

    private void saveOrder(User employee, int number) {
        Order order = new Order(
                "Service " + number,
                "Client",
                "client@sample.pl",
                "123456789",
                employee,
                Date.from(Instant.parse("2026-12-01T09:00:00Z")),
                Date.from(Instant.parse("2026-12-01T10:00:00Z")),
                "W trakcie",
                100,
                1.0,
                new ArrayList<>(),
                "FETCH-" + number
        );
        order.getMaterials().add(new Material("Material " + number, order, false));
        entityManager.persist(order);
    }

    @Test
    void orderListLoadsEmployeeAndMaterialsWithoutNPlusOne() {
        Role role = saveRole("ROLE_EMPLOYEE");
        for (int i = 1; i <= 5; i++) {
            saveOrder(saveUser("Employee " + i, "employee" + i + "@sample.pl", role), i);
        }
        entityManager.flush();
        entityManager.clear();

        var stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        List<Order> orders = orderRepository.findOrdersByUserEmail("client@sample.pl");

        assertThat(orders).hasSize(5);
        for (Order order : orders) {
            assertThat(Hibernate.isInitialized(order.getEmployee())).isTrue();
            assertThat(Hibernate.isInitialized(order.getMaterials())).isTrue();
            assertThat(order.getEmployeeName()).startsWith("Employee");
            assertThat(order.getMaterials()).hasSize(1);
        }
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(3L);
    }

    @Test
    void conversationListLoadsParticipantsClientAndTheirRoles() {
        Role role = saveRole("ROLE_EMPLOYEE");
        User client = saveUser("Client", "client-conversation@sample.pl", role);
        for (int i = 1; i <= 4; i++) {
            User participant = saveUser("Worker " + i, "worker" + i + "@sample.pl", role);
            Conversation conversation = new Conversation(
                    "Conversation " + i,
                    new ArrayList<>(List.of(participant)),
                    new ArrayList<>(),
                    false
            );
            conversation.setClient(client);
            entityManager.persist(conversation);
        }
        entityManager.flush();
        entityManager.clear();

        var stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        List<Conversation> conversations = conversationRepository.findAll();

        assertThat(conversations).hasSize(4);
        for (Conversation conversation : conversations) {
            assertThat(Hibernate.isInitialized(conversation.getParticipants())).isTrue();
            assertThat(Hibernate.isInitialized(conversation.getClient())).isTrue();
            assertThat(conversation.getParticipants()).hasSize(1);
            User participant = conversation.getParticipants().get(0);
            assertThat(Hibernate.isInitialized(participant.getRole())).isTrue();
            assertThat(participant.getRole().getName()).isEqualTo("ROLE_EMPLOYEE");
            assertThat(conversation.getClient().getName()).isEqualTo("Client");
        }
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(3L);
    }

    @Test
    void employeeMessagesUseOneRepositoryQueryInsteadOfOnePerConversation() {
        Role role = saveRole("ROLE_EMPLOYEE");
        User employee = saveUser("Employee", "employee-messages@sample.pl", role);
        User sender = saveUser("Client", "client-messages@sample.pl", role);
        for (int i = 1; i <= 4; i++) {
            Conversation conversation = new Conversation(
                    "Conversation " + i,
                    new ArrayList<>(List.of(employee)),
                    new ArrayList<>(),
                    false
            );
            conversation.setClient(sender);
            entityManager.persist(conversation);
            entityManager.persist(new Message(sender, "Message " + i, conversation, new Date()));
        }
        entityManager.flush();
        entityManager.clear();

        var stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        List<Message> messages = messageRepository.findAllForParticipantId(employee.getId());

        assertThat(messages).hasSize(4);
        for (Message message : messages) {
            assertThat(Hibernate.isInitialized(message.getSender())).isTrue();
            assertThat(Hibernate.isInitialized(message.getConversation())).isTrue();
            assertThat(message.getSender().getName()).isEqualTo("Client");
        }
        assertThat(stats.getPrepareStatementCount()).isLessThanOrEqualTo(3L);
    }

    @Test
    void bulkDeleteRemovesNotificationsForOnlyTheSelectedUser() {
        User first = saveUser("First", "first-alerts@sample.pl", null);
        User second = saveUser("Second", "second-alerts@sample.pl", null);
        entityManager.persist(new pl.lukbol.dyplom.classes.Notification(
                "First notice", new Date(), first, "System"));
        entityManager.persist(new pl.lukbol.dyplom.classes.Notification(
                "Second notice", new Date(), second, "System"));
        entityManager.flush();
        entityManager.clear();

        notificationRepository.deleteAllByUserId(first.getId());
        entityManager.flush();
        entityManager.clear();

        List<pl.lukbol.dyplom.classes.Notification> remaining = notificationRepository.findAll();
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).getUser().getId()).isEqualTo(second.getId());
    }

    @Test
    void sendingNotificationsDoesNotInitializeRecipientsCollections() {
        Role role = saveRole("ROLE_EMPLOYEE");
        User sender = saveUser("Sender", "sender-notifications@sample.pl", role);
        List<Long> recipientIds = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            recipientIds.add(saveUser("Recipient " + i, "recipient" + i + "@sample.pl", role).getId());
        }
        entityManager.flush();
        entityManager.clear();

        var stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        notificationService.createNotification(
                sender.getEmail(), new NotificationRequestDTO("Notice", recipientIds));
        entityManager.flush();

        assertThat(stats.getCollectionFetchCount()).isZero();
        entityManager.clear();
        assertThat(notificationRepository.findAll()).hasSize(5);
    }
}
