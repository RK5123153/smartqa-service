package com.smartqa.knowledge.mq;

/**
 * 「知识文件已就绪」消息体 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>消息体只带「够用」的字段</b>:文件 ID + 知识库 ID + 文件名。
 * 消息是**快照** —— 生产者发出去的那一刻,文件状态就已经定了。
 * 消费者拿到消息后如果发现文件已经不在了(比如用户马上删了),直接跳过就行。
 *
 * <p>⚠️ <b>为什么不把整个文件内容塞进消息</b>:文件可能几十 MB,
 * 塞进消息会让 broker 堆积、还会撞上消息体大小上限。
 * 消息只说「哪个文件好了」,消费者自己去读文件 —— 这是**消息即通知**的用法,
 * 不是**消息即数据**。
 *
 * @param mdStorageId 知识库文件 ID
 * @param kbId        所属知识库 ID
 * @param fileName    原始文件名(日志里好看)
 */
public record MdReadyMessage(long mdStorageId, Long kbId, String fileName) {
}
