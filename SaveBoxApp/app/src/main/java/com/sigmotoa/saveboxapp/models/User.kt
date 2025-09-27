package com.sigmotoa.saveboxapp.models

import java.util.UUID

data class User(
    val email: String,
    val password: String,
    val ownerId: String = UUID.randomUUID().toString()
)