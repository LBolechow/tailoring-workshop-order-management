package pl.lukbol.dyplom.repositories;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pl.lukbol.dyplom.classes.Conversation;
import pl.lukbol.dyplom.classes.Message;

import java.util.List;

public interface MessageRepository extends JpaRepository<Message, Long> {

    @EntityGraph(attributePaths = {"sender", "conversation"})
    List<Message> findByConversation(Conversation conversation);

    @EntityGraph(attributePaths = {"sender", "conversation"})
    Message findTopByConversationOrderByMessageDateDesc(Conversation conversation);

    @Query("""
            SELECT DISTINCT m FROM Message m
            JOIN FETCH m.conversation c
            JOIN c.participants participant
            LEFT JOIN FETCH m.sender
            WHERE participant.id = :userId
            ORDER BY m.messageDate ASC, m.id ASC
            """)
    List<Message> findAllForParticipantId(@Param("userId") Long userId);

    void deleteBySenderId(Long id);
}
