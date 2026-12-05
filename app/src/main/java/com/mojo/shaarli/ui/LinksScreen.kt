suspend fun deleteLink(linkId: Long): Result<Unit> = withContext(Dispatchers.IO) {
    runCatching {
        val cleanBase = baseUrl.trim().trimEnd('/')
        require(cleanBase.isNotEmpty()) { "URL Shaarli manquante" }
        require(apiSecret.isNotBlank()) { "Clé secrète API manquante" }

        val jwt = ShaarliJwtSigner.createHs512Token(apiSecret)
        val endpoint = URL("$cleanBase/api/v1/links/$linkId")
        val connection = (endpoint.openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $jwt")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                val stream = connection.errorStream ?: connection.inputStream
                val errorBody = stream?.let { input ->
                    BufferedReader(InputStreamReader(input, StandardCharsets.UTF_8)).use { it.readText() }
                }.orEmpty()
                error("Erreur HTTP $code lors de la suppression : $errorBody")
            }
        } finally {
            connection.disconnect()
        }
    }
}