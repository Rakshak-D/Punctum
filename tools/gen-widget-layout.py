"""Regenerates the 30 click-target children of app/src/main/res-v2/layout/widget_punctum.xml.
RemoteViews cannot add children at runtime, so the tape columns are declared statically and hidden as needed."""
import re, pathlib
p = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/res-v2/layout/widget_punctum.xml"
s = p.read_text(encoding="utf-8")
hits = "\n".join(f'        <FrameLayout android:id="@+id/hit_{i}" android:layout_width="0dp" android:layout_height="match_parent" android:layout_weight="1" />' for i in range(30))
s = re.sub(r'(<LinearLayout android:id="@\+id/hits"[^>]*>\n).*?(\n    </LinearLayout>)', lambda m: m.group(1) + hits + m.group(2), s, flags=re.S)
p.write_text(s, encoding="utf-8")
print("ok")
