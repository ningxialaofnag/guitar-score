/*
 * Kotlin port of homr 1.0.0 staff_regions.py.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

/**
 * homr StaffRegions: vertical clearance above/below every staff given the
 * set of systems on the page.
 */
class HomrStaffRegions(multiStaffs: List<HomrMultiStaff>) {
    val staffs: List<HomrStaff> = multiStaffs.flatMap { it.staffs }

    private fun overlapsHorizontally(a: HomrStaff, b: HomrStaff): Boolean =
        !(b.minX > a.maxX || a.minX > b.maxX)

    fun getStartOfClosestStaffAbove(staff: HomrStaff): Double {
        val above = staffs.filter { it.minY < staff.minY && overlapsHorizontally(staff, it) }.map { it.maxY }
        if (above.isEmpty()) return 0.0
        return above.max()
    }

    fun getStartOfClosestStaffBelow(staff: HomrStaff): Double {
        val below = staffs.filter { it.maxY > staff.maxY && overlapsHorizontally(staff, it) }.map { it.minY }
        if (below.isEmpty()) return 1e12
        return below.min()
    }
}
