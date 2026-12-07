fun checkCurrentConnectivity(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun registerNetworkCallback() {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            connectivityManager = cm

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val online = checkCurrentConnectivity()
                    _isOnline.value = online
                    ShaarliDiagLog.diag("NET_AVAILABLE online=$online")
                    if (online) {
                        scope.launch {
                            flushQueueAndRefresh(refreshRemote = true)
                        }
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val online = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val wasOnline = _isOnline.value
                    _isOnline.value = online
                    if (!wasOnline && online) {
                        ShaarliDiagLog.diag("NET_VALIDATED_RECONNECTED")
                        scope.launch {
                            flushQueueAndRefresh(refreshRemote = true)
                        }
                    }
                }

                override fun onLost(network: Network) {
                    _isOnline.value = checkCurrentConnectivity()
                    ShaarliDiagLog.diag("NET_LOST")
                }
            }
            networkCallback = callback

            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
        } catch (_: SecurityException) {
            ShaarliDiagLog.diag("NET_CALLBACK_NO_PERMISSION")
        } catch (_: Exception) {
            ShaarliDiagLog.diag("NET_CALLBACK_ERR")
        }
    }