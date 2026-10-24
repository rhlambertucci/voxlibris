package org.voxlibris.readerlab

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** DISCARDABLE, narrow repaging experiment, NOT a general muxer. RFC 3533 / RFC 7845.
 * Accepts only this Android muxer's complete-packet, one-logical-stream pages.
 * Headers, Opus packets, pre-skip and final granule position remain unchanged.
 */
fun compactOgg(source: File, target: File) {
    data class Page(val header: ByteArray, val lacing: ByteArray, val body: ByteArray)
    val pages=mutableListOf<Page>(); val data=source.readBytes(); var offset=0
    while(offset<data.size) {
        check(String(data,offset,4,Charsets.US_ASCII)=="OggS" && data[offset+4].toInt()==0)
        val count=data[offset+26].toInt() and 255
        val header=data.copyOfRange(offset,offset+27)
        val lacing=data.copyOfRange(offset+27,offset+27+count)
        val size=lacing.sumOf { it.toInt() and 255 }
        val body=data.copyOfRange(offset+27+count,offset+27+count+size)
        check(header[5].toInt() and 1==0 && lacing.isNotEmpty() && lacing.last().toInt() and 255<255)
        pages.add(Page(header,lacing,body)); offset+=27+count+size
    }
    check(pages.size>=3 && String(pages[0].body.take(8).toByteArray(),Charsets.US_ASCII)=="OpusHead")
    check(String(pages[1].body.take(8).toByteArray(),Charsets.US_ASCII)=="OpusTags")
    check(pages.all { it.header.copyOfRange(14,18).contentEquals(pages[0].header.copyOfRange(14,18)) })
    val output=ByteArrayOutputStream(); var sequence=0
    fun write(group:List<Page>) {
        val header=group.last().header.copyOf()
        val lacing=group.flatMap { it.lacing.toList() }.toByteArray()
        check(lacing.size<=255)
        header[26]=lacing.size.toByte()
        ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).putInt(18,sequence++).putInt(22,0)
        val page=header+lacing+group.fold(ByteArray(0)) { bytes,item -> bytes+item.body }
        var crc=0
        page.forEach { byte ->
            crc=crc xor ((byte.toInt() and 255) shl 24)
            repeat(8) { crc=if(crc and Int.MIN_VALUE!=0) (crc shl 1) xor 0x04c11db7 else crc shl 1 }
        }
        ByteBuffer.wrap(page).order(ByteOrder.LITTLE_ENDIAN).putInt(22,crc)
        output.write(page)
    }
    write(listOf(pages[0])); write(listOf(pages[1]))
    val group=mutableListOf<Page>(); var laces=0
    pages.drop(2).forEach { page ->
        if(group.size>=50 || laces+page.lacing.size>255) { write(group); group.clear(); laces=0 }
        group.add(page); laces+=page.lacing.size
    }
    if(group.isNotEmpty()) write(group)
    target.writeBytes(output.toByteArray())
}
