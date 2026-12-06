package com.capilearnai.course;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One check of a coding question: Python run after the student's code; it passes when it raises nothing. */
@Entity
@Table(name = "question_tests")
public class QuestionTest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, length = 200)
    private String label;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String code;

    protected QuestionTest() {
    }

    QuestionTest(Question question, int position, String label, String code) {
        this.question = question;
        this.position = position;
        this.label = label;
        this.code = code;
    }

    public Long getId() {
        return id;
    }

    public int getPosition() {
        return position;
    }

    public String getLabel() {
        return label;
    }

    public String getCode() {
        return code;
    }
}
