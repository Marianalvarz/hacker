package com.sigmotoa.saveboxapp.data

import com.sigmotoa.saveboxapp.models.User

object UserManager {
private val users = mutableListOf<User>()

fun registerUser(email: String, password: String): User {
    val newUser = User(email, password)
    users.add(newUser)
    return newUser
}

fun loginUser(email: String, password: String): User? {
        return users.find { it.email == email && it.password == password }
    }

fun getAllUsers(): List<User> = users
}