package com.dsnox.aurix

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity

/** Invite friends, get free ad-free VIP days. */
class InviteActivity : ComponentActivity() {
    private val gold = Color.parseColor("#F2C14E")
    private val goldDark = Color.parseColor("#C98A2B")

    override fun onResume() {
        super.onResume()
        build()
        if (Backend.enabled) Backend.background {
            if (Backend.syncNow(this)) runOnUiThread { if (!isDestroyed) build() }
        }
    }

    private fun goldBackground(radius: Int) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(Color.parseColor("#FBE3B0"), Color.parseColor("#F0B35E"))).apply { cornerRadius = dp(radius).toFloat() }

    private fun card(title: String, body: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.parseColor("#1D1B19"), 16)
        addView(label(title, 17f, Color.parseColor("#F6DCA4")).apply {
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            background = rounded(Color.parseColor("#2A2723"), 16)
        })
        addView(body)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(14), 0, 0) }
    }

    private fun vipText(ms: Long): String {
        val minutes = ms / 60_000
        return when {
            minutes >= 24 * 60 -> "${minutes / (24 * 60)}d ${minutes / 60 % 24}h"
            minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
            else -> "${minutes}m"
        }
    }

    private fun build() {
        val code = Invite.code(this)
        val friends = Invite.friends(this)
        val earned = Invite.days(friends)
        val content = column().apply { setPadding(dp(16), dp(8), dp(16), dp(28)) }

        content.addView(FrameLayout(this).apply {
            addView(iconButton(R.drawable.ic_back, "Back") { finish() },
                FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
        }, LinearLayout.LayoutParams(-1, dp(52)))
        content.addView(label("Invite Friends", 32f).apply {
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        })
        content.addView(label("Get up to 1 year free VIP", 19f, gold).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(6))
        })
        content.addView(FrameLayout(this).apply {
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    gradientType = GradientDrawable.RADIAL_GRADIENT
                    gradientRadius = dp(110).toFloat()
                    colors = intArrayOf(Color.parseColor("#55F2C14E"), Color.TRANSPARENT)
                }
            }, FrameLayout.LayoutParams(dp(230), dp(190), Gravity.CENTER))
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_crown) },
                FrameLayout.LayoutParams(dp(130), dp(130), Gravity.CENTER))
        }, LinearLayout.LayoutParams(-1, dp(190)))

        // Milestones: every friend adds a day; these are the stops along the way.
        val strip = LinearLayout(this)
        Invite.milestones.forEach { n ->
            val reached = friends >= n
            strip.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(Color.parseColor(if (reached) "#3A2F1B" else "#26252A"))
                        if (reached) setStroke(dp(2), gold)
                    }
                    addView(ImageView(context).apply {
                        setImageResource(if (reached) R.drawable.ic_gift else R.drawable.ic_lock)
                        if (!reached) imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#8E8E93"))
                    }, LinearLayout.LayoutParams(dp(30), dp(30)))
                    addView(label("+${Invite.days(n)} ${if (n == 1) "day" else "days"}", 14f,
                        if (reached) Color.WHITE else MUTED).apply {
                        typeface = Typeface.DEFAULT_BOLD
                        setPadding(dp(6), dp(4), dp(6), 0)
                    })
                }, LinearLayout.LayoutParams(dp(92), dp(92)))
                addView(label(if (n == 1) "Friend 1" else "Friends $n", 13f, MUTED).apply { setPadding(0, dp(6), 0, 0) })
            }, LinearLayout.LayoutParams(dp(104), -2))
        }
        content.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(strip)
        })

        // The share button says what a friend is worth.
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = goldBackground(30)
            setPadding(0, dp(12), 0, dp(12))
            contentDescription = "Share to friends"
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_share)
                    imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#3A2400"))
                }, LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(label("Share to Friends", 20f, Color.parseColor("#3A2400")).apply {
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(dp(10), 0, 0, 0)
                })
            })
            addView(label("1 friend = 1 day VIP", 13f, Color.parseColor("#6B4A12")).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-2, -2))
            setOnClickListener {
                Invite.shareApp(this@InviteActivity)
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })

        content.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(4))
            addView(label("Invite Code: $code", 17f).apply { typeface = Typeface.DEFAULT_BOLD })
            addView(label("COPY", 13f, gold).apply {
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(14), dp(6), dp(6), dp(6))
                setOnClickListener {
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("Invite code", code))
                    message("Code copied")
                }
            })
        })

        // Enter a friend's code.
        val input = EditText(this).apply {
            hint = I18n.tr("Friend's code")
            setHintTextColor(MUTED)
            setTextColor(Color.WHITE)
            setSingleLine()
            filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(8))
            background = null
            setPadding(dp(18), 0, dp(8), 0)
        }
        content.addView(card("Enter Friend's code", LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.parseColor("#2B2926"), 26)
            addView(input, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(label("Enter", 15f, Color.parseColor("#3A2400")).apply {
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = goldBackground(20)
                setOnClickListener { enter(input.text.toString().trim(), code) }
            }, LinearLayout.LayoutParams(dp(84), dp(38)).apply { marginEnd = dp(6) })
        }.let { row ->
            FrameLayout(this).apply {
                setPadding(dp(14), dp(14), dp(14), dp(16))
                addView(row, FrameLayout.LayoutParams(-1, -2))
            }
        }))

        // VIP time left.
        val left = Wallet(this).adFreeLeft()
        content.addView(card("Your free VIP", LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(16), dp(20), dp(12))
                addView(ImageView(context).apply { setImageResource(R.drawable.ic_crown) }, LinearLayout.LayoutParams(dp(44), dp(44)))
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), 0, 0, 0)
                    addView(label(if (left > 0) vipText(left) else "0", 26f).apply { typeface = Typeface.DEFAULT_BOLD })
                    addView(label("Ad-free time left", 13f, MUTED))
                })
            })
            addView(LinearLayout(context).apply {
                listOf("$friends" to "Friends invited", "$earned" to "VIP days you earned").forEach { (big, small) ->
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(0, dp(10), 0, dp(14))
                        addView(label(big, 22f).apply { typeface = Typeface.DEFAULT_BOLD })
                        addView(label(small, 12f, MUTED))
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
            })
        }))

        // How it works.
        content.addView(card("How To Earn VIP", LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(16), dp(8), dp(16))
            listOf(R.drawable.ic_share to "Share APP", R.drawable.ic_check to "Friend enters code",
                R.drawable.ic_crown to "Both get VIP").forEachIndexed { i, (icon, text) ->
                if (i > 0) addView(label("\u25B8", 16f, MUTED), LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(4), 0, dp(4), dp(20)) })
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    addView(ImageView(context).apply {
                        setImageResource(icon)
                        scaleType = ImageView.ScaleType.CENTER
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#3A3128")) }
                        if (icon != R.drawable.ic_crown) imageTintList = android.content.res.ColorStateList.valueOf(gold)
                    }, LinearLayout.LayoutParams(dp(60), dp(60)))
                    addView(label(text, 13f).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }))

        content.addView(card("Rules", label(
            "1. Both of you get VIP only when your friend is a new user of Nova Player.\n\n" +
                "2. Your friend gets ${Invite.JOINER_HOURS} hours of ad-free VIP when they enter your code. You get " +
                "${Invite.DAYS_PER_FRIEND} day for every friend, up to ${Invite.MAX_DAYS} days (1 year).\n\n" +
                "3. VIP means no ads. The Privacy Folder never shows ads anyway.\n\n" +
                "4. Uninstalling the app removes your VIP days.\n\n" +
                "5. VIP days obtained by cheating will be withdrawn.", 14f).apply {
                setPadding(dp(16), dp(14), dp(16), dp(16))
            }))
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }

    private fun enter(typed: String, own: String) {
        val installed = packageManager.getPackageInfo(packageName, 0).firstInstallTime
        when {
            !Invite.isCode(typed) -> message("A code has 8 letters and numbers")
            typed == own -> message("You cannot use your own code")
            System.currentTimeMillis() - installed > Config.NEW_USER_DAYS * 24 * 60 * 60_000L ->
                message("Codes work only in the first ${Config.NEW_USER_DAYS} days after installing the app")
            else -> {
                message("Checking the code…")
                Backend.background {
                    val (ok, text) = Backend.redeem(this, typed)
                    runOnUiThread {
                        if (isDestroyed) return@runOnUiThread
                        android.app.AlertDialog.Builder(this).setTitle(if (ok) "VIP added" else "Code not used")
                            .setMessage(text).setPositiveButton(I18n.tr("OK"), null).show()
                        build()
                    }
                }
            }
        }
    }
}
