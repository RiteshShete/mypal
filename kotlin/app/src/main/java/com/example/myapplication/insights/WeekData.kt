package com.example.myapplication.insights

import android.content.Context
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.events.isoDay
import com.example.myapplication.rhythm.dayBounds
import com.example.myapplication.rhythm.ensureRoutineBlocks

/** Reads one week (Monday [start]) from the local database. Call off the main thread. */
suspend fun loadWeek(ctx: Context, start: String): WeekData {
    ensureRoutineBlocks(ctx, isoDay(System.currentTimeMillis())) // so routine days not yet shown still count as due
    val db = AppDatabase.get(ctx); val dao = db.rhythm(); val end = plusDays(start, 7)
    val from = dayBounds(start).first; val to = dayBounds(end).first
    return WeekData(start, from, to, dao.blocksBetween(start, end), dao.sessionsBetween(from, to), db.moods().since(start).filter { it.date < end }, dao.routines())
}
