package com.capilearnai.ai;

import com.capilearnai.ai.domain.MaterialDigest;
import com.capilearnai.ai.domain.MaterialDigest.Digest;
import com.capilearnai.ai.domain.MaterialDigest.Source;
import com.capilearnai.course.ModuleMaterial;
import com.capilearnai.course.ModuleMaterialRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** Builds the material text the AI reads for a module, from the teacher's notes and uploaded files. */
@Service
public class MaterialDigestService {

    private final ModuleMaterialRepository materials;
    /** How much material the AI reads per module (AI_MAX_MATERIAL_CHARS). Smaller suits free hosted plans. */
    private final int maxChars;

    public MaterialDigestService(ModuleMaterialRepository materials,
                                 @Value("${app.ai.max-material-chars:" + MaterialDigest.DEFAULT_MAX_CHARS + "}") int maxChars) {
        this.materials = materials;
        this.maxChars = maxChars > 0 ? maxChars : MaterialDigest.DEFAULT_MAX_CHARS;
    }

    @Transactional(readOnly = true)
    public Digest forModule(Long moduleId) {
        List<Source> sources = new ArrayList<>();
        for (ModuleMaterial m : materials.findByModule(moduleId)) {
            sources.add(new Source(m.getTitle(), m.getContent()));
        }
        return MaterialDigest.of(sources, maxChars);
    }
}
