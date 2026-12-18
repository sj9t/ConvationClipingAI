package com.convation.clipingai.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelCatalogAndLicenseTest {

    @Test
    fun `all models have unique ids and valid non-empty file names`() {
        val ids = ModelCatalog.allModels.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        ModelCatalog.allModels.forEach { spec ->
            assertFalse(spec.fileName.isBlank())
            if (spec.downloadUrl.isNotBlank()) {
                assertTrue(
                    "Invalid URL for ${spec.id}: ${spec.downloadUrl}",
                    spec.downloadUrl.startsWith("https://")
                )
            }
            assertFalse(
                "Placeholder Convation HF URL should never be shipped: ${spec.id}",
                spec.downloadUrl.contains("huggingface.co/Convation/")
            )
        }
    }

    @Test
    fun `third party license registry documents dependencies and models`() {
        assertTrue(LicenseRegistry.entries.size >= 15)
        assertTrue(LicenseRegistry.entries.any { it.name.contains("Qwen3-VL") })
        assertTrue(LicenseRegistry.entries.any { it.name.contains("Sherpa-ONNX") })
    }
}
