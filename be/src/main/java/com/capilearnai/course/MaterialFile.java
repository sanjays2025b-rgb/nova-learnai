package com.capilearnai.course;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

/** Raw bytes of an uploaded material, stored apart so material listings never load them. */
@Entity
@Table(name = "material_files")
public class MaterialFile {

    @Id
    @Column(name = "material_id")
    private Long materialId;

    @Lob
    @Basic(fetch = FetchType.LAZY)
    @Column(nullable = false, columnDefinition = "LONGBLOB")
    private byte[] data;

    protected MaterialFile() {
    }

    public MaterialFile(Long materialId, byte[] data) {
        this.materialId = materialId;
        this.data = data;
    }

    public Long getMaterialId() {
        return materialId;
    }

    public byte[] getData() {
        return data;
    }
}
