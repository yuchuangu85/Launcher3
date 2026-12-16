/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.util

import java.io.PrintWriter

/** Utility class to write text with indentation */
class PrettyPrinter(private val writer: PrintWriter, private val prefix: String) {

    fun print(key: String, value: Any?) = writer.println("$prefix$key : $value")

    fun printDataObject(key: String, value: Any?) {
        val str = value.toString()
        val out = StringBuilder()
        var level = 0

        fun indent() = prefix + " ".repeat(level * 4)

        var i = 0
        while (i < str.length) {
            when (val char = str[i]) {
                '(',
                '[' -> {
                    out.append(char).append("\n")
                    level++
                    out.append(indent())
                }
                ')',
                ']' -> {
                    out.append("\n")
                    level--
                    out.append(indent()).append(char)
                }
                ',' -> {
                    out.append(char).append("\n").append(indent())
                    // Skip the space that usually follows a comma in toString()
                    if (i + 1 < str.length && str[i + 1] == ' ') i++
                }
                else -> out.append(char)
            }
            i++
        }
        print(key, out)
    }
}
