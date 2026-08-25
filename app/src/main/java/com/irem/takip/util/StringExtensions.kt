package com.irem.takip.util

/**
 * Türkçe karakterleri normalize eder
 * ş->s, ç->c, ğ->g, ü->u, ö->o, ı->i
 */
fun String.turkishNormalize(): String {
    return this.lowercase()
        .replace('ş', 's')
        .replace('ç', 'c')
        .replace('ğ', 'g')
        .replace('ü', 'u')
        .replace('ö', 'o')
        .replace('ı', 'i')
        .replace('İ', 'i')
}

/**
 * Parçalı arama yapar - Türkçe karakter hassasiyeti yok
 * Örnek: "ko" -> "Köseoğlu" bulur
 * Örnek: "2 k" -> "28-48 Kelepçe" bulur
 */
fun String.containsPartial(query: String): Boolean {
    if (query.isBlank()) return true
    
    val normalized = this.turkishNormalize()
    val normalizedQuery = query.trim().turkishNormalize()
    
    // Boşluklara göre parçala
    val parts = normalizedQuery.split(Regex("\\s+"))
    
    // Her parça metnin içinde var mı kontrol et
    return parts.all { part ->
        part.isNotBlank() && normalized.contains(part)
    }
}
