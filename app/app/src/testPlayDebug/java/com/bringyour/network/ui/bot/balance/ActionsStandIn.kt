package com.bringyour.network.ui.bot.balance

import java.lang.reflect.Proxy

/**
 * Stands for a page's [actions]: each call is noted with its values and answers nothing. Compose asks
 * the stand-in whether it is the one it saw before, which Object's own methods answer and none notes.
 */
internal fun <T : Any> actionsStandIn(actions: Class<T>, called: (String, List<Any?>) -> Unit = { _, _ -> }): T = actions.cast(
    Proxy.newProxyInstance(actions.classLoader, arrayOf(actions)) { proxy, method, values ->
        when {
            method.declaringClass != Any::class.java -> {
                called(method.name, values.orEmpty().toList())
                null
            }
            method.name == "equals" -> values!![0] === proxy
            method.name == "hashCode" -> System.identityHashCode(proxy)
            else -> actions.simpleName
        }
    },
)!!
