package com.capilearnai.teacher;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.MaterialFile;
import com.capilearnai.course.MaterialFileRepository;
import com.capilearnai.course.ModuleMaterial;
import com.capilearnai.course.ModuleMaterialRepository;
import com.capilearnai.learning.domain.MaterialKind;
import com.capilearnai.material.MaterialTextExtractor;
import com.capilearnai.teacher.TeacherDtos.Material;
import com.capilearnai.teacher.TeacherDtos.NoteRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

/** Base material a teacher adds to a module: typed notes and uploaded files. */
@Service
public class MaterialService {

    static final int PREVIEW_CHARS = 1500;
    static final int MAX_MATERIALS_PER_MODULE = 30;

    private final ModuleMaterialRepository materials;
    private final MaterialFileRepository files;
    private final MaterialTextExtractor extractor;
    private final TeacherAccess access;

    public MaterialService(ModuleMaterialRepository materials, MaterialFileRepository files, MaterialTextExtractor extractor,
                           TeacherAccess access) {
        this.materials = materials;
        this.files = files;
        this.extractor = extractor;
        this.access = access;
    }

    @Transactional
    public Material addNote(Long teacherId, Long moduleId, NoteRequest request) {
        CourseModule module = access.module(teacherId, moduleId);
        int position = nextPosition(moduleId);
        ModuleMaterial note = materials.saveAndFlush(ModuleMaterial.note(module, request.title().trim(), request.content().strip(), position));
        return toDto(note);
    }

    @Transactional
    public Material updateNote(Long teacherId, Long materialId, NoteRequest request) {
        ModuleMaterial material = access.material(teacherId, materialId);
        if (material.getKind() != MaterialKind.NOTE) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Uploaded files can't be edited; rename or replace them instead.");
        }
        material.updateNote(request.title().trim(), request.content().strip());
        materials.flush();
        return toDto(material);
    }

    @Transactional
    public Material rename(Long teacherId, Long materialId, String title) {
        ModuleMaterial material = access.material(teacherId, materialId);
        material.rename(title.trim());
        materials.flush();
        return toDto(material);
    }

    @Transactional
    public Material upload(Long teacherId, Long moduleId, MultipartFile file, String title) {
        CourseModule module = access.module(teacherId, moduleId);
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Choose a file to upload.");
        }
        String fileName = safeFileName(file.getOriginalFilename());
        MaterialTextExtractor.typeOf(fileName); // rejects unsupported types before reading the bytes
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw ApiException.badRequest(ErrorCodes.UNREADABLE_FILE, "The upload could not be read. Please try again.");
        }
        String text = extractor.extract(fileName, bytes);
        String displayTitle = title == null || title.isBlank() ? stripExtension(fileName) : title.trim();
        if (displayTitle.length() > 200) {
            displayTitle = displayTitle.substring(0, 200);
        }
        ModuleMaterial material = materials.saveAndFlush(ModuleMaterial.file(module, displayTitle, text, fileName,
                file.getContentType() == null ? "application/octet-stream" : file.getContentType(), bytes.length,
                nextPosition(moduleId)));
        files.save(new MaterialFile(material.getId(), bytes));
        return toDto(material);
    }

    @Transactional
    public void delete(Long teacherId, Long materialId) {
        ModuleMaterial material = access.material(teacherId, materialId);
        files.findById(materialId).ifPresent(files::delete);
        materials.delete(material);
    }

    @Transactional(readOnly = true)
    public List<Material> list(Long teacherId, Long moduleId) {
        access.module(teacherId, moduleId);
        return materials.findByModule(moduleId).stream().map(MaterialService::toDto).toList();
    }

    /** File download for the owning teacher. */
    @Transactional(readOnly = true)
    public Download teacherDownload(Long teacherId, Long materialId) {
        return download(access.material(teacherId, materialId));
    }

    public record Download(String fileName, String contentType, byte[] data) {
    }

    @Transactional(readOnly = true)
    public Download download(ModuleMaterial material) {
        if (material.getKind() != MaterialKind.FILE) {
            throw ApiException.notFound(ErrorCodes.NOT_FOUND, "This material has no file.");
        }
        MaterialFile file = files.findById(material.getId())
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "File not found."));
        return new Download(material.getFileName(), material.getContentType(), file.getData());
    }

    private int nextPosition(Long moduleId) {
        int max = materials.maxPosition(moduleId);
        if (materials.findByModule(moduleId).size() >= MAX_MATERIALS_PER_MODULE) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED,
                    "A module can hold up to " + MAX_MATERIALS_PER_MODULE + " materials.");
        }
        return max + 1;
    }

    public static Material toDto(ModuleMaterial m) {
        String content = m.getContent() == null ? "" : m.getContent();
        boolean file = m.getKind() == MaterialKind.FILE;
        boolean truncated = file && content.length() > PREVIEW_CHARS;
        return new Material(m.getId(), m.getKind(), m.getTitle(), truncated ? content.substring(0, PREVIEW_CHARS) : content,
                truncated, m.getFileName(), m.getContentType(), m.getFileSize(), content.length(),
                m.getCreatedAt().toString(), m.getUpdatedAt().toString());
    }

    static String safeFileName(String original) {
        String name = original == null ? "upload" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\r\\n\"]", "").strip();
        if (name.isEmpty()) {
            name = "upload";
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
