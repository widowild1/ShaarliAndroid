LaunchedEffect(incomingShare) {
    if (incomingShare != null) {
        currentScreen = "links"
        draftUrl = incomingShare.url
        draftTitle = incomingShare.title
        addLinkError = null
        if (availableTags.isEmpty()) {
            triggerTagsRefresh(delayMs = 200L)
        }
        showAddDialog = true
        onConsumeShare()
    }
}
