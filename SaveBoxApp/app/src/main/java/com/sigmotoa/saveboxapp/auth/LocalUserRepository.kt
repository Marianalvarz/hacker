package com.sigmotoa.saveboxapp.auth

data class LocalUser(
    val email: String,
    val password: String
)

object LocalUserRepository {

    private val users = mutableListOf<LocalUser>()

    fun registerUser(email: String, password: String): Boolean {
        if (users.any { it.email == email }) return false
        users.add(LocalUser(email, password))
        android.util.Log.d("USERS", "Usuarios registrados: $users") // 👈 Ver en Logcat
        return true
    }

    fun loginUser(email: String, password: String): Boolean {
        return users.any { it.email == email && it.password == password }
    }

    fun getUsers(): List<LocalUser> = users
}