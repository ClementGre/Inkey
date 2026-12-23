package io.github.clementgre.inkey.ai

/** The answer stopped before its end, where only a whole one is of use. */
class CutShort : Exception("Too long, select less text")
