package net.stellafield.lumintap

import android.content.Context
import android.view.DragEvent
import android.view.View

internal class WalletOrder(private val c: Context) {
    private val prefs = c.getSharedPreferences("lumintap_cards",0)
    private fun read(key: String) = prefs.getString(key,"").orEmpty().split(',').filter { it.isNotEmpty() }
    private val pinned = read("wallet_pins").toMutableSet()
    private val order = read("wallet_order").withIndex().associate { it.value to it.index }
    val cards = (HceProfiles.list(c,null).map { CardFace.profile(c,it) } +
        CardStore(c).list().map { CardFace.uid(it) }).sortedWith(
            compareBy<CardFace> { it.id !in pinned }.thenBy { order[it.id] ?: Int.MAX_VALUE }
        )
    fun pinned(id: String) = id in pinned

    fun pin(id: String) {
        if (!pinned.remove(id)) pinned.add(id)
        persist(cards.map { it.id })
    }

    private fun persist(ids: List<String>) {
        pinned.retainAll(ids.toSet())
        prefs.edit().putString("wallet_pins",pinned.joinToString(","))
            .putString("wallet_order",ids.joinToString(",")).apply()
        CardWidget.refresh(c)
    }

    fun bind(view: View,face: CardFace,menu: () -> Unit,refresh: () -> Unit) {
        view.setOnLongClickListener {
            if (c.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled ||
                cards.size < 2 || !it.startDragAndDrop(null,View.DragShadowBuilder(it),face,0)) menu()
            true
        }
        view.setOnDragListener { v,event ->
            val source = event.localState as? CardFace ?: return@setOnDragListener false
            when (event.action) {
                DragEvent.ACTION_DRAG_ENTERED -> if (source !== face) v.alpha = 0.65f
                DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> v.alpha = 1f
                DragEvent.ACTION_DROP -> {
                    if (source === face) menu()
                    else {
                        val ids = cards.map { it.id }.toMutableList()
                        val target = ids.indexOf(face.id)
                        if (target < 0 || !ids.remove(source.id)) return@setOnDragListener false
                        ids.add(target,source.id)
                        if (pinned(face.id)) pinned.add(source.id) else pinned.remove(source.id)
                        persist(ids)
                        v.post { refresh() }
                    }
                }
            }
            true
        }
    }
}
