package com.capilearnai.course;

import com.capilearnai.learning.domain.MaterialKind;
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

/**
 * Teacher base material for a module: a typed note or an uploaded file.
 * For files, {@code content} holds the text extracted at upload time; the bytes are in {@link MaterialFile}.
 */
@Entity
@Table(name = "module_materials")
public class ModuleMaterial {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_id", nullable = false)
    private CourseModule module;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MaterialKind kind;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String content;

    @Column(name = "file_name")
    private String fileName;

    @Column(name = "content_type", length = 120)
    private String contentType;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(nullable = false)
    private int position;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ModuleMaterial() {
    }

    public static ModuleMaterial note(CourseModule module, String title, String content, int position) {
        ModuleMaterial m = new ModuleMaterial(module, MaterialKind.NOTE, title, content, position);
        return m;
    }

    public static ModuleMaterial file(CourseModule module, String title, String extractedText, String fileName,
                                      String contentType, long size, int position) {
        ModuleMaterial m = new ModuleMaterial(module, MaterialKind.FILE, title, extractedText, position);
        m.fileName = fileName;
        m.contentType = contentType;
        m.fileSize = size;
        return m;
    }

    private ModuleMaterial(CourseModule module, MaterialKind kind, String title, String content, int position) {
        Instant now = Instant.now();
        this.module = module;
        this.kind = kind;
        this.title = title;
        this.content = content;
        this.position = position;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateNote(String title, String content) {
        this.title = title;
        this.content = content;
        this.updatedAt = Instant.now();
    }

    public void rename(String title) {
        this.title = title;
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public CourseModule getModule() {
        return module;
    }

    public MaterialKind getKind() {
        return kind;
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public String getFileName() {
        return fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public int getPosition() {
        return position;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
