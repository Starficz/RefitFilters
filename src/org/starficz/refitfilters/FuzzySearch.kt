package org.starficz.refitfilters

import com.fs.starfarer.api.combat.DamageType
import com.fs.starfarer.api.combat.WeaponAPI
import com.fs.starfarer.api.loading.FighterWingSpecAPI
import com.fs.starfarer.api.loading.WeaponSpecAPI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pre-indexed tiered token-hybrid search for weapon and fighter pickers.
 *
 * Splits the query into normalized alphanumeric tokens (all tokens must match across the item's
 * fields, enabling cross-field queries like "scy beam" or "low tech bomber") and scores against
 * three weighted tiers:
 *   1. Primary (x1.00): item name (fighters strip the automatic " Wing" suffix)
 *   2. Origin  (x0.80): manufacturer (excluding generic "Common"), source mod name & ID, or "Vanilla"
 *   3. Meta    (x0.65): role, damage/mount type, PD, EMP, beam (strict word-start / acronym only)
 *
 * Returns 0 for no match (filtered out), 1 for blank queries, and > 0 for match quality (higher
 * ranks first; pure origin/meta matches tie cleanly so stable sorting preserves the active sort key).
 */
object FuzzySearch {
    private val STOPWORDS = setOf("of", "the", "and", "in", "for", "a", "an")

    private val SEARCHABLE_MOUNT_TYPES = setOf(
        WeaponAPI.WeaponType.BALLISTIC,
        WeaponAPI.WeaponType.ENERGY,
        WeaponAPI.WeaponType.MISSILE,
        WeaponAPI.WeaponType.HYBRID,
        WeaponAPI.WeaponType.SYNERGY,
        WeaponAPI.WeaponType.COMPOSITE,
        WeaponAPI.WeaponType.UNIVERSAL
    )

    internal class PreppedField(
        val norm: String,
        val compact: String,
        val words: Array<String>,
        val initAll: String,
        val initNoStop: String
    )

    internal class SearchDoc(
        val primary: List<PreppedField>,
        val origin: List<PreppedField>,
        val meta: List<PreppedField>
    )

    // Plain-data caches keyed by spec ID (no Starsector spec objects retained; XStream-safe).
    private val weaponCache = HashMap<String, SearchDoc>(512)
    private val fighterCache = HashMap<String, SearchDoc>(128)

    fun clearCache() {
        weaponCache.clear()
        fighterCache.clear()
    }

    fun scoreWeapon(query: String, spec: WeaponSpecAPI, searchByOrigin: Boolean): Int {
        if (query.isBlank()) return 1
        val id = spec.weaponId
        val doc = if (id.isNullOrEmpty()) {
            buildWeaponDoc(spec)
        } else {
            weaponCache.getOrPut(id) { buildWeaponDoc(spec) }
        }
        return scoreDoc(query, doc, searchByOrigin)
    }

    fun scoreFighter(query: String, spec: FighterWingSpecAPI, searchByOrigin: Boolean): Int {
        if (query.isBlank()) return 1
        val id = spec.id
        val doc = if (id.isNullOrEmpty()) {
            buildFighterDoc(spec)
        } else {
            fighterCache.getOrPut(id) { buildFighterDoc(spec) }
        }
        return scoreDoc(query, doc, searchByOrigin)
    }

    private fun buildWeaponDoc(spec: WeaponSpecAPI): SearchDoc {
        val primary = ArrayList<String>(1)
        spec.weaponName?.takeIf { it.isNotBlank() }?.let { primary.add(it) }

        val origin = ArrayList<String>(4)
        spec.manufacturer?.trim()?.takeIf { it.isNotEmpty() && !it.equals("Common", ignoreCase = true) }?.let {
            origin.add(it)
        }
        val mod = spec.sourceMod
        if (mod != null) {
            mod.name?.takeIf { it.isNotBlank() }?.let { origin.add(it) }
            mod.id?.takeIf { it.isNotBlank() }?.let { origin.add(it) }
        } else {
            origin.add("Vanilla")
        }

        val meta = ArrayList<String>(8)
        spec.primaryRoleStr?.takeIf { it.isNotBlank() }?.let { meta.add(it) }
        when (spec.damageType) {
            DamageType.KINETIC -> meta.add("Kinetic")
            DamageType.HIGH_EXPLOSIVE -> {
                meta.add("High Explosive")
                meta.add("HE")
            }
            DamageType.ENERGY -> meta.add("Energy")
            DamageType.FRAGMENTATION -> {
                meta.add("Fragmentation")
                meta.add("Frag")
            }
            else -> Unit
        }
        val wType = spec.type
        if (wType != null && wType in SEARCHABLE_MOUNT_TYPES) {
            meta.add(wType.displayName)
        }
        val mountType = spec.mountType
        if (mountType != null && mountType != wType && mountType in SEARCHABLE_MOUNT_TYPES) {
            meta.add(mountType.displayName)
        }
        if (spec.isBeam) meta.add("Beam")
        val hints = spec.aiHints
        if (hints != null) {
            if (WeaponAPI.AIHints.PD in hints || WeaponAPI.AIHints.PD_ONLY in hints || WeaponAPI.AIHints.PD_ALSO in hints) {
                meta.add("PD")
                meta.add("Point Defense")
            }
            if (WeaponAPI.AIHints.STRIKE in hints) {
                meta.add("Strike")
            }
        }
        val derived = spec.derivedStats
        if (derived != null && (derived.empPerShot > 0f || derived.empPerSecond > 0f)) {
            meta.add("EMP")
        }

        return buildDoc(primary, origin, meta)
    }

    private fun buildFighterDoc(spec: FighterWingSpecAPI): SearchDoc {
        val variant = spec.variant
        val hullSpec = variant?.hullSpec
        val hullName = hullSpec?.hullName?.takeIf { it.isNotBlank() }
            ?: spec.wingName?.removeSuffix(" Wing")?.takeIf { it.isNotBlank() }
            ?: ""
        val displayName = variant?.displayName?.takeIf { it.isNotBlank() } ?: ""

        val primary = ArrayList<String>(2)
        if (hullName.isNotEmpty()) {
            primary.add(hullName)
            if (displayName.isNotEmpty()) primary.add("$hullName $displayName")
        }

        val origin = ArrayList<String>(4)
        hullSpec?.manufacturer?.trim()?.takeIf { it.isNotEmpty() && !it.equals("Common", ignoreCase = true) }?.let {
            origin.add(it)
        }
        val mod = spec.sourceMod ?: hullSpec?.sourceMod
        if (mod != null) {
            mod.name?.takeIf { it.isNotBlank() }?.let { origin.add(it) }
            mod.id?.takeIf { it.isNotBlank() }?.let { origin.add(it) }
        } else {
            origin.add("Vanilla")
        }

        val meta = ArrayList<String>(3)
        spec.role?.name?.takeIf { it.isNotBlank() }?.let { meta.add(it) }
        spec.roleDesc?.takeIf { it.isNotBlank() }?.let { meta.add(it) }
        if (displayName.isNotEmpty()) meta.add(displayName)

        return buildDoc(primary, origin, meta)
    }

    internal fun buildDoc(primary: List<String>, origin: List<String>, meta: List<String>): SearchDoc =
        SearchDoc(prepList(primary), prepList(origin), prepList(meta))

    private fun prepList(rawList: List<String>): List<PreppedField> {
        if (rawList.isEmpty()) return emptyList()
        val seen = HashSet<String>(rawList.size * 2)
        val out = ArrayList<PreppedField>(rawList.size)
        for (raw in rawList) {
            val pf = prepField(raw)
            if (pf.norm.isNotEmpty() && seen.add(pf.norm)) {
                out.add(pf)
            }
        }
        return out
    }

    internal fun prepField(raw: String): PreppedField {
        val len = raw.length
        val words = ArrayList<String>(4)
        val normSb = StringBuilder(len)
        val cur = StringBuilder(len)
        for (i in 0 until len) {
            val ch = raw[i]
            if (ch.isLetterOrDigit()) {
                if (cur.isNotEmpty() && ch.isUpperCase() && i > 0) {
                    val prev = raw[i - 1]
                    if (prev.isLowerCase() || prev.isDigit()) {
                        words.add(cur.toString())
                        cur.setLength(0)
                    }
                }
                val lo = ch.lowercaseChar()
                cur.append(lo)
                normSb.append(lo)
            } else {
                if (cur.isNotEmpty()) {
                    words.add(cur.toString())
                    cur.setLength(0)
                }
                if (normSb.isNotEmpty() && normSb[normSb.length - 1] != ' ') {
                    normSb.append(' ')
                }
            }
        }
        if (cur.isNotEmpty()) words.add(cur.toString())
        if (normSb.isNotEmpty() && normSb[normSb.length - 1] == ' ') {
            normSb.setLength(normSb.length - 1)
        }

        val wordArr = words.toTypedArray()
        val compSb = StringBuilder(len)
        val initAllSb = StringBuilder(wordArr.size)
        val initNoStopSb = StringBuilder(wordArr.size)
        for (w in wordArr) {
            compSb.append(w)
            if (wordArr.size >= 2) {
                initAllSb.append(w[0])
                if (w !in STOPWORDS) initNoStopSb.append(w[0])
            }
        }
        return PreppedField(
            norm = normSb.toString(),
            compact = compSb.toString(),
            words = wordArr,
            initAll = initAllSb.toString(),
            initNoStop = initNoStopSb.toString()
        )
    }

    internal fun scoreDoc(query: String, doc: SearchDoc, searchByOrigin: Boolean): Int {
        if (query.isBlank()) return 1
        val normalized = normalizeQuery(query)
        if (normalized.isEmpty()) return 0
        val tokens = normalized.split(' ')

        var phraseBonus = 0
        if (tokens.size >= 2) {
            for (pf in doc.primary) {
                if (normalized == pf.norm) phraseBonus = max(phraseBonus, 120)
                else if (pf.norm.contains(normalized)) phraseBonus = max(phraseBonus, 80)
            }
            if (searchByOrigin) {
                for (pf in doc.origin) {
                    if (normalized == pf.norm) phraseBonus = max(phraseBonus, 102)
                    else if (pf.norm.contains(normalized)) phraseBonus = max(phraseBonus, 68)
                }
            }
            for (pf in doc.meta) {
                if (normalized == pf.norm) phraseBonus = max(phraseBonus, 84)
                else if (pf.norm.contains(normalized)) phraseBonus = max(phraseBonus, 56)
            }
        }

        var total = 0.0
        for (tok in tokens) {
            var best = 0.0
            for (pf in doc.primary) {
                val sc = scoreField(tok, pf, allowMidSub = true, allowTypo = true, allowSubseq = true)
                if (sc > best) best = sc.toDouble()
            }
            if (searchByOrigin) {
                for (pf in doc.origin) {
                    val sc = scoreField(tok, pf, allowMidSub = false, allowTypo = true, allowSubseq = false)
                    val weighted = sc * 0.80
                    if (weighted > best) best = weighted
                }
            }
            for (pf in doc.meta) {
                val sc = scoreField(tok, pf, allowMidSub = false, allowTypo = false, allowSubseq = false)
                if (sc >= 780) {
                    val weighted = sc * 0.65
                    if (weighted > best) best = weighted
                }
            }
            if (best <= 0.0) return 0
            total += best
        }

        return (total / tokens.size).toInt() + phraseBonus
    }

    private fun normalizeQuery(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (i in 0 until raw.length) {
            val ch = raw[i]
            if (ch.isLetterOrDigit()) {
                sb.append(ch.lowercaseChar())
            } else if (sb.isNotEmpty() && sb[sb.length - 1] != ' ') {
                sb.append(' ')
            }
        }
        if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') {
            sb.setLength(sb.length - 1)
        }
        return sb.toString()
    }

    private fun scoreField(
        tok: String,
        pf: PreppedField,
        allowMidSub: Boolean,
        allowTypo: Boolean,
        allowSubseq: Boolean
    ): Int {
        val fn = pf.norm
        if (fn.isEmpty()) return 0
        val lt = tok.length

        // 1. Exact match (normalized or compact)
        if (tok == fn) return 1000
        val fc = pf.compact
        if (tok == fc) return 990

        // 2. Full-string prefix (normalized or compact)
        if (fn.startsWith(tok)) return 950 - min(40, fn.length - lt)
        if (lt >= 3 && fc.startsWith(tok)) return 930 - min(40, fc.length - lt)

        val words = pf.words

        // 3. Exact word or word prefix
        for (i in words.indices) {
            if (tok == words[i]) return if (i == 0) 940 else 910
        }
        for (i in words.indices) {
            val w = words[i]
            if (w.startsWith(tok)) return (if (i == 0) 900 else 870) - min(30, w.length - lt)
        }

        // 4. Word-initial acronym (e.g. "hil", "uwc", "sotf", "rat", "swp", "pd", "tpc")
        val ia = pf.initAll
        if (ia.isNotEmpty() && lt >= 2) {
            val ins = pf.initNoStop
            if (tok == ia || tok == ins) return 880
            if (lt >= 3 && (ia.startsWith(tok) || ins.startsWith(tok))) return 820
            if (lt >= 3) {
                var pi = 0
                for (i in 0 until ia.length) {
                    if (ia[i] == tok[pi]) {
                        if (++pi == lt) return 780
                    }
                }
            }
        }

        // 5. Contiguous mid-word substring (len >= 4, Primary tier only — avoids 3-char mod/name floods)
        if (allowMidSub && lt >= 4) {
            val pos = fn.indexOf(tok)
            if (pos >= 0) return 760 - min(40, pos)
            val pos2 = fc.indexOf(tok)
            if (pos2 >= 0) return 740 - min(40, pos2)
        }

        // 6. Boundary-weighted FZF / Smith-Waterman subsequence (Primary only, e.g. "hvd", "hac", "lac", "amb")
        if (allowSubseq && lt >= 3) {
            val sw = fzfSubsequence(tok, fn)
            if (sw > 0) return sw
        }

        // 7. Bounded typo tolerance
        if (allowTypo) {
            // 4-char tokens: full-word adjacent transposition only (e.g. "flka" -> "flak"), zero FP flood
            if (lt == 4) {
                for (w in words) {
                    if (isSingleTransposition(tok, w)) return 690
                }
                return 0
            }
            // 5+ char tokens: Optimal String Alignment (Damerau-Levenshtein)
            if (lt >= 5) {
                val maxFullD = if (lt <= 7) 1 else 2
                var bestD = 99
                var bestExact = false
                val t0 = tok[0]
                val checkCompact = words.size >= 2 && abs(fc.length - lt) <= maxFullD
                val limit = if (checkCompact) words.size + 1 else words.size
                for (k in 0 until limit) {
                    val w = if (k < words.size) words[k] else fc
                    val lw = w.length
                    if (lw < 4) continue
                    if (abs(lw - lt) <= maxFullD) {
                        val allowedD = if (w[0] == t0 || maxFullD == 1) maxFullD else 1
                        val d = damerauLevenshtein(tok, w, allowedD)
                        if (d <= allowedD && d < bestD) {
                            bestD = d
                            bestExact = true
                        }
                    }
                    if (lw > lt && w[0] == t0 && bestD > 1) {
                        val dp = prefixDL1(tok, w)
                        if (dp <= 1 && dp < bestD) {
                            bestD = dp
                            bestExact = false
                        }
                    }
                }
                if (bestD <= maxFullD) {
                    return (if (bestD == 1) 680 else 560) + (if (bestExact) 20 else 0)
                }
            }
        }

        return 0
    }

    /**
     * FZF v2 / Smith-Waterman local-alignment subsequence scorer for multi-word abbreviations
     * (e.g. "hvd" -> "Hypervelocity Driver", "hac" -> "Heavy Autocannon", "amb" -> "Antimatter Blaster").
     * Requires the first character to land on a word boundary and at least two matched characters on
     * word boundaries, mapped to 650..700 so exact origin IDs/acronyms still outrank loose subsequences.
     */
    private fun fzfSubsequence(tok: String, fn: String): Int {
        val m = tok.length
        val n = fn.length
        if (m < 3 || m > n) return 0

        // Fast O(n) subsequence pre-check before allocating DP arrays.
        var pi = 0
        for (j in 0 until n) {
            if (fn[j] == tok[pi]) {
                if (++pi == m) break
            }
        }
        if (pi < m) return 0

        val negInf = -1_000_000_000
        var prevM = IntArray(n) { negInf }
        var prevB = IntArray(n)
        var prevC = IntArray(n)
        var curM = IntArray(n)
        var curB = IntArray(n)
        var curC = IntArray(n)

        val t0 = tok[0]
        var anyFirst = false
        for (j in 0 until n) {
            val isBoundary = j == 0 || fn[j - 1] == ' '
            if (isBoundary && fn[j] == t0) {
                prevM[j] = 16 + if (j == 0) 16 else 8
                prevB[j] = 1
                prevC[j] = 1
                anyFirst = true
            }
        }
        if (!anyFirst) return 0

        for (i in 1 until m) {
            val ti = tok[i]
            curM.fill(negInf)
            curB.fill(0)
            curC.fill(0)
            var bestGapSc = negInf
            var bestGapB = 0
            for (j in i until n) {
                if (fn[j] == ti) {
                    val isBoundary = fn[j - 1] == ' '
                    val bAdd = if (isBoundary) 1 else 0
                    val bBon = if (isBoundary) 8 else 0
                    var candSc = negInf
                    var candB = 0
                    var candC = 1
                    val pm = prevM[j - 1]
                    if (pm > negInf / 2) {
                        val cBon = 6 + if (prevC[j - 1] >= 2) 4 else 0
                        candSc = pm + 16 + max(bBon, cBon)
                        candB = prevB[j - 1] + bAdd
                        candC = prevC[j - 1] + 1
                    }
                    if (bestGapSc > negInf / 2) {
                        val gSc = bestGapSc + 16 + bBon
                        if (gSc > candSc) {
                            candSc = gSc
                            candB = bestGapB + bAdd
                            candC = 1
                        }
                    }
                    curM[j] = candSc
                    curB[j] = candB
                    curC[j] = candC
                }
                if (bestGapSc > negInf / 2) bestGapSc -= 1
                val pmPrev = prevM[j - 1]
                if (pmPrev > negInf / 2) {
                    val startGap = pmPrev - 3
                    if (startGap > bestGapSc) {
                        bestGapSc = startGap
                        bestGapB = prevB[j - 1]
                    }
                }
            }
            val tm = prevM; prevM = curM; curM = tm
            val tb = prevB; prevB = curB; curB = tb
            val tc = prevC; prevC = curC; curC = tc
        }

        var bestSc = negInf
        var bestBh = 0
        for (j in 0 until n) {
            if (prevM[j] > bestSc) {
                bestSc = prevM[j]
                bestBh = prevB[j]
            }
        }
        val ideal = 32 + (m - 1) * 24
        if (bestBh < 2 || bestSc * 100 < ideal * 68) return 0
        val ratio = min(1.0, bestSc.toDouble() / ideal.toDouble())
        return 650 + (ratio * 50.0).toInt()
    }

    private fun isSingleTransposition(a: String, b: String): Boolean {
        val n = a.length
        if (n != b.length) return false
        var d1 = -1
        var d2 = -1
        for (i in 0 until n) {
            if (a[i] != b[i]) {
                if (d1 < 0) d1 = i
                else if (d2 < 0) d2 = i
                else return false
            }
        }
        return d2 == d1 + 1 && a[d1] == b[d2] && a[d2] == b[d1]
    }

    private fun damerauLevenshtein(a: String, b: String, maxDist: Int): Int {
        val la = a.length
        val lb = b.length
        if (abs(la - lb) > maxDist) return maxDist + 1
        if (a == b) return 0
        var prev2 = IntArray(lb + 1)
        var prev1 = IntArray(lb + 1) { it }
        var curr = IntArray(lb + 1)
        for (i in 1..la) {
            curr[0] = i
            val ca = a[i - 1]
            var rowMin = i
            for (j in 1..lb) {
                val cb = b[j - 1]
                val cost = if (ca == cb) 0 else 1
                var v = min(min(prev1[j] + 1, curr[j - 1] + 1), prev1[j - 1] + cost)
                if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb) {
                    val t = prev2[j - 2] + 1
                    if (t < v) v = t
                }
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > maxDist) return maxDist + 1
            val tmp = prev2
            prev2 = prev1
            prev1 = curr
            curr = tmp
        }
        return prev1[lb]
    }

    private fun prefixDL1(q: String, w: String): Int {
        val lq = q.length
        val lw = w.length
        if (lq > lw + 1) return 2
        val hi = min(lw, lq + 1)
        val lo = max(1, lq - 1)
        var prev2 = IntArray(hi + 1)
        var prev1 = IntArray(hi + 1) { it }
        var curr = IntArray(hi + 1)
        for (i in 1..lq) {
            curr[0] = i
            val ca = q[i - 1]
            var rowMin = i
            for (j in 1..hi) {
                val cb = w[j - 1]
                val cost = if (ca == cb) 0 else 1
                var v = min(min(prev1[j] + 1, curr[j - 1] + 1), prev1[j - 1] + cost)
                if (i > 1 && j > 1 && ca == w[j - 2] && q[i - 2] == cb) {
                    val t = prev2[j - 2] + 1
                    if (t < v) v = t
                }
                curr[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > 1) return 2
            val tmp = prev2
            prev2 = prev1
            prev1 = curr
            curr = tmp
        }
        var best = 2
        for (j in lo..hi) {
            if (prev1[j] < best) best = prev1[j]
        }
        return best
    }
}
