package com.capilearnai.assistant;

import com.capilearnai.assistant.domain.AssistantMode;
import com.capilearnai.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "assistant_messages")
public class AssistantMessage {

    public enum Sender { USER, ASSISTANT }

    /** AI: produced by the language model. RULES: grounded answer built from platform data. USER: typed by the student. */
    public enum Source { USER, AI, RULES }

    /** TEXT: a normal chat message. PRACTICE: a practice question asked in the chat (payload holds it). */
    public enum Kind { TEXT, PRACTICE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Column(name = "course_id")
    private Long courseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 12)
    private Sender sender;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AssistantMode mode;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Source source;

    /** Groups the messages of one chat; null for answers from the older one-shot assistant. */
    @Column(name = "conversation_id", length = 36)
    private String conversationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Kind kind = Kind.TEXT;

    /** JSON for a practice question: the question, the right answer and the student's choice. */
    @Column(columnDefinition = "TEXT")
    private String payload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AssistantMessage() {
    }

    public AssistantMessage(User student, Long courseId, Sender sender, AssistantMode mode, String content, Source source) {
        this.student = student;
        this.courseId = courseId;
        this.sender = sender;
        this.mode = mode;
        this.content = content;
        this.source = source;
        this.createdAt = Instant.now();
    }

    /** A message in a chat conversation. */
    public static AssistantMessage chat(User student, Long courseId, String conversationId, Sender sender, String content,
                                        Source source) {
        AssistantMessage m = new AssistantMessage(student, courseId, sender, AssistantMode.GENERAL, content, source);
        m.conversationId = conversationId;
        return m;
    }

    /** A practice question asked by the assistant; {@code content} is the question text, {@code payload} the details. */
    public static AssistantMessage practice(User student, Long courseId, String conversationId, String content, String payload) {
        AssistantMessage m = chat(student, courseId, conversationId, Sender.ASSISTANT, content, Source.AI);
        m.kind = Kind.PRACTICE;
        m.payload = payload;
        return m;
    }

    public void updatePayload(String payload) {
        this.payload = payload;
    }

    public Long getId() {
        return id;
    }

    public Long getCourseId() {
        return courseId;
    }

    public String getConversationId() {
        return conversationId;
    }

    public Kind getKind() {
        return kind;
    }

    public String getPayload() {
        return payload;
    }

    public Sender getSender() {
        return sender;
    }

    public AssistantMode getMode() {
        return mode;
    }

    public String getContent() {
        return content;
    }

    public Source getSource() {
        return source;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
