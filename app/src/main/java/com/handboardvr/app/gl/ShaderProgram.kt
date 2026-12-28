package com.handboardvr.app.gl

import android.opengl.GLES30
import android.util.Log

/**
 * Lightweight OpenGL ES 3.0 shader compiler & program wrapper.
 */
class ShaderProgram(vertexSource: String, fragmentSource: String) {
    val id: Int

    init {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val info = GLES30.glGetProgramInfoLog(program)
            Log.e(TAG, "Program link error: $info")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        id = program
    }

    fun use() = GLES30.glUseProgram(id)

    fun uniform(name: String): Int = GLES30.glGetUniformLocation(id, name)

    fun delete() {
        GLES30.glDeleteProgram(id)
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val info = GLES30.glGetShaderInfoLog(shader)
            Log.e(TAG, "Shader compile error ($type): $info")
        }
        return shader
    }

    companion object {
        private const val TAG = "ShaderProgram"
    }
}
