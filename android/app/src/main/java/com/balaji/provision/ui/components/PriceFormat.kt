package com.balaji.provision.ui.components

import com.balaji.provision.domain.model.formatRupees

/** The offer badge: what the customer saves in money, never a percentage. */
fun formatSaving(savedPaise: Long): String = formatRupees(savedPaise) + " OFF"
