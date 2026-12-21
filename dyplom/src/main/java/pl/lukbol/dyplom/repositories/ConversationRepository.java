package pl.lukbol.dyplom.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import pl.lukbol.dyplom.classes.Conversation;

import java.util.List;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    @Override
    @EntityGraph(attributePaths = {"participants", "participants.role", "client", "client.role"})
    List<Conversation> findAll();

    List<Conversation> findConversationByClient_Id(Long clientId);

    List<Conversation> findByParticipants_Id(Long userId);


}
