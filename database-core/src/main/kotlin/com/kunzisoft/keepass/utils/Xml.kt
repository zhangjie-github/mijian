package com.kunzisoft.keepass.utils

import org.xmlpull.v1.XmlSerializer

object Xml {
    fun newSerializer(): XmlSerializer = org.kxml2.io.KXmlSerializer()
}
